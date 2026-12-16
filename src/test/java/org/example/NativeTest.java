package org.example;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NativeTest {

    private static final String EXAMPLE_LIB = System.getProperty("example.library");

    interface ExampleLibrary {

        double calculate(int a, double b, float c);

        @NativeName("identity64")
        long identity(long value);

        float half(float value);

        @NativeName("ascii_length")
        long length(String text);

        @NativeName("store_value")
        void store(int value);

        @NativeName("read_value")
        int read();
    }

    interface MathLibrary {

        double sqrt(double x);

        double pow(double x, double y);

        double hypot(double x, double y);
    }

    interface StandardLibrary {

        @NativeName("getpid")
        int getProcessId();

        @NativeName("abs")
        int absoluteValue(int value);
    }

    interface MissingLibrary {
    }

    interface MissingFunctionLibrary {

        int nonexistentFunction();
    }

    interface BlankAnnotationLibrary {

        @NativeName("   ")
        int read();
    }

    interface BooleanParamLibrary {

        long identity64(boolean value);
    }

    interface BoxedParamLibrary {

        float half(Float value);
    }

    interface StringReturnLibrary {

        String read();
    }

    interface BoxedReturnLibrary {

        Float half(float value);
    }

    interface MismatchedSignatureLibrary {

        double half(float value);
    }

    @ParameterizedTest
    @CsvSource({
            "2, 3.5, 4.0",
            "4, 3.0, 2.0",
            "-3, 1.5, 2.0",
            "0, 5.25, -4.0"
    })
    @DisplayName("calculate вычисляет результат для разных аргументов")
    void calculate_shouldComputeResultForMixedPrimitives(int a, double b, float c) {
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertThat(example.calculate(a, b, c)).isCloseTo(a + b * c, Offset.offset(1e-7));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 42, 500000000000L, -500000000000L, Long.MAX_VALUE, Long.MIN_VALUE})
    @DisplayName("identity работает с NativeName")
    void identity_shouldPreserveInt64Value(long value) {
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertThat(example.identity(value)).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(floats = {-2.5f, 5.f, 0.f})
    @DisplayName("half делит float пополам")
    void half_shouldDivideFloatByTwo(float value) {
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertThat(example.half(value)).isCloseTo(value / 2, Offset.offset(1e-4f));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 123, -7, Integer.MAX_VALUE, Integer.MIN_VALUE})
    @DisplayName("store и read сохраняют и возвращают переданное значение")
    void store_shouldPersistValueForSubsequentRead(int value) {
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        example.store(value);

        assertThat(example.read()).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Hello", "", "123!_+./\n"})
    @DisplayName("length возвращает длину валидной ASCII-строки")
    void length_shouldReturnLengthForValidAsciiStrings(String text) {
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertThat(example.length(text)).isEqualTo(text.length());
    }

    @Test
    @DisplayName("length отклоняет null, нулевой символ и не-ASCII строки")
    void length_shouldThrowForInvalidStrings() {
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertThatThrownBy(() -> example.length(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> example.length("ab\0cd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> example.length("Русский")).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "16.0, 2.0, 10.0, 3.0, 4.0",
            "25.0, 3.0, 3.0, 5.0, 12.0"
    })
    @DisplayName("load позволяет чередовать и повторять вызовы из нескольких библиотек")
    void load_shouldInterleaveAndRepeatCallsAcrossMultipleLibraries(
            double sqrtArg,
            double base,
            double exponent,
            double legA,
            double legB
    ) {
        MathLibrary math = Native.load("libm.so.6", MathLibrary.class);
        StandardLibrary libc = Native.load("libc.so.6", StandardLibrary.class);
        ExampleLibrary example = Native.load(EXAMPLE_LIB, ExampleLibrary.class);

        assertThat(math.sqrt(sqrtArg)).isCloseTo(Math.sqrt(sqrtArg), Offset.offset(1e-7));
        assertThat(libc.absoluteValue(-42)).isEqualTo(42);
        assertThat(example.calculate(2, 3.5, 4.0f)).isCloseTo(16.0, Offset.offset(1e-7));
        assertThat(math.pow(base, exponent)).isCloseTo(Math.pow(base, exponent), Offset.offset(1e-7));
        assertThat(libc.getProcessId()).isPositive();
        assertThat(math.hypot(legA, legB)).isCloseTo(Math.hypot(legA, legB), Offset.offset(1e-7));
        assertThat(math.sqrt(sqrtArg)).isCloseTo(Math.sqrt(sqrtArg), Offset.offset(1e-7));
    }

    @ParameterizedTest
    @ValueSource(strings = {"libdoes_not_exist.so", "/nonexistent/path/libfake.so"})
    @DisplayName("load бросает исключение при отсутствии библиотеки")
    void load_shouldThrowWhenLibraryIsMissing(String libraryName) {
        assertThatThrownBy(() -> Native.load(libraryName, MissingLibrary.class))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("load бросает исключение при пустом имени библиотеки")
    void load_shouldThrowWhenLibraryNameIsBlank(String libraryName) {
        assertThatThrownBy(() -> Native.load(libraryName, MissingLibrary.class))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("load бросает исключение при отсутствии функции в библиотеке")
    void load_shouldThrowWhenFunctionIsMissing() {
        assertThatThrownBy(() -> Native.load(EXAMPLE_LIB, MissingFunctionLibrary.class))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("load бросает исключение при попытке загрузить повреждённый файл")
    void load_shouldThrowWhenLibraryFileIsInvalid(@TempDir Path tempDir) throws IOException {
        Path brokenLibrary = tempDir.resolve("libbroken.so");
        Files.writeString(brokenLibrary, "smth wrong");

        assertThatThrownBy(() -> Native.load(brokenLibrary.toString(), MissingLibrary.class))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("load бросает исключение при пустом значении @NativeName")
    void load_shouldThrowWhenNativeNameIsBlank() {
        assertThatThrownBy(() -> Native.load(EXAMPLE_LIB, BlankAnnotationLibrary.class))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("load бросает исключение при передаче обычного класса")
    void load_shouldThrowWhenIfcIsClass() {
        assertThatThrownBy(() -> Native.load(EXAMPLE_LIB, Integer.class))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(classes = {
            BooleanParamLibrary.class,
            BoxedParamLibrary.class,
            StringReturnLibrary.class,
            BoxedReturnLibrary.class
    })
    @DisplayName("load бросает исключение для неподдерживаемых типов параметров и результата")
    void load_shouldThrowForUnsupportedSignatureTypes(Class<?> libraryInterface) {
        assertThatThrownBy(() -> Native.load(EXAMPLE_LIB, libraryInterface))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Несовпадение типа возврата с C-сигнатурой не бросает исключение, но искажает результат")
    void half_shouldReturnCorruptedValueWhenReturnTypeMismatchesC() {
        MismatchedSignatureLibrary mismatched = Native.load(EXAMPLE_LIB, MismatchedSignatureLibrary.class);

        assertThat(mismatched.half(-2.5f))
                .isNotCloseTo(-1.25, Offset.offset(1e-3));
    }

    @ParameterizedTest
    @ValueSource(ints = {-42, 0, 17})
    @DisplayName("load без имени библиотеки связывает стандартные функции C")
    void load_shouldBindDefaultLibraryFunctions(int value) {
        StandardLibrary std = Native.load(StandardLibrary.class);

        assertThat(std.absoluteValue(value)).isEqualTo(Math.abs(value));
        assertThat(std.getProcessId()).isPositive();
    }

    @Test
    @DisplayName("load без имени библиотеки бросает исключение, если символа нет в libc")
    void load_shouldThrowWhenFunctionIsMissingInDefaultLookup() {
        assertThatThrownBy(() -> Native.load(MissingFunctionLibrary.class))
                .isInstanceOf(IllegalStateException.class);
    }
}
