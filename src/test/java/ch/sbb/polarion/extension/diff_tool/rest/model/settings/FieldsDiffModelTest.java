package ch.sbb.polarion.extension.diff_tool.rest.model.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FieldsDiffModelTest {

    private static Stream<Arguments> serializedModels() {
        return Stream.of(
                Arguments.of(null, List.of()),
                Arguments.of("", List.of()),
                Arguments.of("some badly formatted string", List.of()),
                Arguments.of(String.format(
                        "-----BEGIN DIFF FIELDS-----%1$s" +
                        "[\"approver\",\"scope\"]%1$s" +
                        "-----END DIFF FIELDS-----%1$s",
                        System.lineSeparator()), List.of("approver", "scope")),
                Arguments.of(String.format(
                        "-----BEGIN DIFF FIELDS-----%1$s" +
                        "{\"wrong\":\"value\"}%1$s" +
                        "-----END DIFF FIELDS-----%1$s",
                        System.lineSeparator()), List.of())
        );
    }

    @ParameterizedTest
    @MethodSource("serializedModels")
    void deserializesDiffFields(String serialized, List<String> expectedFields) {
        FieldsDiffModel model = new FieldsDiffModel();
        model.deserialize(serialized);

        assertEquals(expectedFields, model.getDiffFields());
    }

    @Test
    void survivesSerializationRoundTrip() {
        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("approver", "scope")).build();
        model.setBundleTimestamp("12345");

        FieldsDiffModel restored = new FieldsDiffModel();
        restored.deserialize(model.serialize());

        assertEquals(List.of("approver", "scope"), restored.getDiffFields());
        assertEquals("12345", restored.getBundleTimestamp());
    }

    @Test
    void keepsOnlyListedFieldsInGivenOrder() {
        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("scope", "approver")).build();

        assertEquals(List.of("approver", "scope"), model.filterFields(List.of("approver", "common", "scope")));
    }

    @Test
    void keepsNoFieldWhenNoneListed() {
        FieldsDiffModel model = new FieldsDiffModel();

        assertEquals(List.of(), model.filterFields(List.of("approver", "scope")));
    }
}
