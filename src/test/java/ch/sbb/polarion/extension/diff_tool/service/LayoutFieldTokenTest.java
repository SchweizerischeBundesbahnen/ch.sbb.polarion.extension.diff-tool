package ch.sbb.polarion.extension.diff_tool.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutFieldTokenTest {

    @Test
    void testPlainField() {
        LayoutFieldToken token = parse(" status ");

        assertEquals("status", token.token());
        assertEquals("status", token.fieldId());
        assertNull(token.renderType());
        assertNull(token.linkRoles());
        assertFalse(token.noStructure());
    }

    @Test
    void testRenderType() {
        LayoutFieldToken token = parse("severity as IMAGE-TEXT-BG-COLOR");

        assertEquals("severity", token.fieldId());
        assertEquals("image-text-bg-color", token.renderType());
    }

    @Test
    void testLinkRoles() {
        LayoutFieldToken token = parse("linkedWorkItems:{relates_to; depends_on} as linked-workitem-in-document");

        assertEquals("linkedWorkItems", token.fieldId());
        assertEquals(List.of("relates_to", "depends_on"), List.copyOf(token.linkRoles()));
        assertNull(token.renderType());
        assertFalse(token.noStructure());
    }

    @Test
    void testEmptyLinkRolesMeanAllRoles() {
        assertNull(parse("linkedWorkItems:{ ; }").linkRoles());
    }

    @Test
    void testNoStructure() {
        LayoutFieldToken token = parse("linkedWorkItems:no-structure as linked-workitem-in-document");

        assertEquals("linkedWorkItems", token.fieldId());
        assertTrue(token.noStructure());
        assertNull(token.linkRoles());
        assertNull(token.renderType());
    }

    @Test
    void testLinkedWorkItemInDocumentIsNoRenderType() {
        LayoutFieldToken token = parse("linkedWorkItems as Linked-WorkItem-In-Document");

        assertNull(token.renderType());
        assertEquals("linkedWorkItems as Linked-WorkItem-In-Document", token.token());
        assertTrue(token.rendersSameAs(parse("linkedWorkItems")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void testBlankEntryIsNoToken(String entry) {
        assertNull(LayoutFieldToken.parse(entry));
    }

    @Test
    void testParseListKeepsOrderAndSkipsEmptyEntries() {
        List<LayoutFieldToken> tokens = LayoutFieldToken.parseList("severity, status,,linkedWorkItems:{a;b}");

        assertEquals(List.of("severity", "status", "linkedWorkItems"), tokens.stream().map(LayoutFieldToken::fieldId).toList());
        assertEquals(Set.of("a", "b"), tokens.get(2).linkRoles());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void testParseListOfNothing(String fields) {
        assertTrue(LayoutFieldToken.parseList(fields).isEmpty());
    }

    @Test
    void testRendersSameAsIgnoresSpellingAndRoleOrder() {
        assertTrue(parse("linkedWorkItems:{a;b} as text").rendersSameAs(parse(" linkedWorkItems:{b; a} as TEXT")));
    }

    @Test
    void testRendersSameAsComparesEveryPart() {
        LayoutFieldToken token = parse("linkedWorkItems:{a} as text");

        assertFalse(token.rendersSameAs(parse("status:{a} as text")));
        assertFalse(token.rendersSameAs(parse("linkedWorkItems:{a} as image")));
        assertFalse(token.rendersSameAs(parse("linkedWorkItems as text")));
        assertFalse(parse("linkedWorkItems").rendersSameAs(parse("linkedWorkItems:no-structure")));
    }

    private static LayoutFieldToken parse(String entry) {
        LayoutFieldToken token = LayoutFieldToken.parse(entry);
        assertNotNull(token);
        return token;
    }
}
