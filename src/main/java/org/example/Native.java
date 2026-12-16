package org.example;

import lombok.experimental.UtilityClass;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

@UtilityClass
public class Native {

    private static final Map<Class<?>, ValueLayout> TYPE_MAPPINGS = Map.of(
            int.class, ValueLayout.JAVA_INT,
            long.class, ValueLayout.JAVA_LONG,
            float.class, ValueLayout.JAVA_FLOAT,
            double.class, ValueLayout.JAVA_DOUBLE
    );

    public <T> T load(String lib, Class<T> libIfc) {
        if (lib == null || lib.isBlank()) {
            throw new IllegalArgumentException("Не передано или передано пустое имя библиотеки");
        } else if (libIfc == null || !libIfc.isInterface()) {
            throw new IllegalArgumentException("Не передан интерфейс библиотеки");
        }

        Arena arena = Arena.ofAuto();
        SymbolLookup library = openLibrary(lib, arena);
        Map<Method, MethodHandle> bindings = bindMethods(libIfc, library, lib);

        return libIfc.cast(Proxy.newProxyInstance(
                libIfc.getClassLoader(),
                new Class<?>[]{libIfc},
                new NativeInvocationHandler(arena, bindings)
        ));
    }

    public <T> T load(Class<T> libIfc) {
        if (libIfc == null || !libIfc.isInterface()) {
            throw new IllegalArgumentException("Не передан интерфейс библиотеки");
        }

        Arena arena = Arena.ofAuto();
        SymbolLookup lookup = Linker.nativeLinker().defaultLookup();
        Map<Method, MethodHandle> bindings = bindMethods(libIfc, lookup, "libc");

        return libIfc.cast(Proxy.newProxyInstance(
                libIfc.getClassLoader(),
                new Class<?>[]{libIfc},
                new NativeInvocationHandler(arena, bindings)
        ));
    }


    private SymbolLookup openLibrary(String libraryName, Arena arena) {
        try {
            Path path = Path.of(libraryName);
            if (Files.isRegularFile(path)) {
                return SymbolLookup.libraryLookup(path, arena);
            }
            return SymbolLookup.libraryLookup(libraryName, arena);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Не удалось загрузить библиотеку: " + libraryName, e);
        }
    }

    private Map<Method, MethodHandle> bindMethods(Class<?> ifc, SymbolLookup lookup, String libraryName) {
        Linker linker = Linker.nativeLinker();
        Map<Method, MethodHandle> bindings = new HashMap<>();

        for (Method method : ifc.getMethods()) {
            if (Modifier.isStatic(method.getModifiers())
                    || method.isDefault()
                    || method.getDeclaringClass() == Object.class) {
                continue;
            }

            String nativeName = resolveNativeName(method);
            MemorySegment symbol = lookup.find(nativeName)
                    .orElseThrow(() -> new IllegalStateException(
                            "Функция " + nativeName + " не найдена в библиотеке " + libraryName
                    ));

            FunctionDescriptor descriptor = buildDescriptor(method);
            bindings.put(method, linker.downcallHandle(symbol, descriptor));
        }

        return bindings;
    }

    private String resolveNativeName(Method method) {
        NativeName annotation = method.getAnnotation(NativeName.class);

        if (annotation != null && annotation.value().isBlank()) {
            throw new IllegalArgumentException("@NativeName использован с пустой строкой " + method.getName());
        }

        return annotation != null ? annotation.value() : method.getName();
    }

    private FunctionDescriptor buildDescriptor(Method method) {
        Class<?>[] paramTypes = method.getParameterTypes();
        MemoryLayout[] argLayouts = new MemoryLayout[paramTypes.length];

        for (int i = 0; i < paramTypes.length; ++i) {
            argLayouts[i] = parameterLayout(paramTypes[i]);
        }

        Class<?> returnType = method.getReturnType();
        if (returnType == void.class) {
            return FunctionDescriptor.ofVoid(argLayouts);
        }

        return FunctionDescriptor.of(returnLayout(returnType), argLayouts);
    }

    private MemoryLayout parameterLayout(Class<?> type) {
        if (type == String.class) {
            return ValueLayout.ADDRESS;
        }

        ValueLayout layout = TYPE_MAPPINGS.get(type);

        if (layout == null) {
            throw new IllegalArgumentException("Неподдерживаемый тип параметра " + type.getName());
        }

        return layout;
    }

    private MemoryLayout returnLayout(Class<?> type) {
        ValueLayout layout = TYPE_MAPPINGS.get(type);

        if (layout == null) {
            throw new IllegalArgumentException("Неподдерживаемый тип результата " + type.getName());
        }

        return layout;
    }
}
