package org.example;

import org.assertj.core.data.Offset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
}
