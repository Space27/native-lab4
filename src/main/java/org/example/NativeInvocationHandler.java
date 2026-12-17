package org.example;

import lombok.RequiredArgsConstructor;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

@RequiredArgsConstructor
class NativeInvocationHandler implements InvocationHandler {

    // держим как поле, чтобы GC не трогал арену
    private final Arena arena;
    private final Map<Method, MethodHandle> bindings;

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        if (method.getDeclaringClass() == Object.class) {
            return switch (method.getName()) {
                case "toString" ->
                        proxy.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(proxy));
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> method.invoke(this, args);
            };
        }

        MethodHandle handle = bindings.get(method);
        if (handle == null) {
            throw new UnsupportedOperationException("Метод не связан: " + method.getName());
        }

        if (args == null) {
            return handle.invokeWithArguments();
        }

        Class<?>[] paramTypes = method.getParameterTypes();
        if (!hasStringParam(paramTypes)) {
            return handle.invokeWithArguments(args);
        }

        try (Arena callArena = Arena.ofConfined()) {
            Object[] converted = new Object[args.length];
            for (int i = 0; i < args.length; ++i) {
                if (paramTypes[i] == String.class) {
                    converted[i] = allocateAsciiString(callArena, (String) args[i], method);
                } else {
                    converted[i] = args[i];
                }
            }
            return handle.invokeWithArguments(converted);
        }
    }

    private static boolean hasStringParam(Class<?>[] paramTypes) {
        return Arrays.stream(paramTypes).anyMatch(type -> type == String.class);
    }

    private static MemorySegment allocateAsciiString(Arena arena, String text, Method method) {
        if (text == null) {
            throw new IllegalArgumentException("Аргумент String не может быть null в методе " + method.getName());
        }
        text.chars().forEach(ch -> {
            if (ch == '\0') {
                throw new IllegalArgumentException("Строка содержит нулевой символ в методе " + method.getName());
            } else if (ch > 0x7F) {
                throw new IllegalArgumentException("Строка содержит не-ASCII символ в методе " + method.getName());
            }
        });
        return arena.allocateFrom(text, StandardCharsets.US_ASCII);
    }
}
