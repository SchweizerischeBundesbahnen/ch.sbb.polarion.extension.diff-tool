package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentContentAnchorsPairTest {

    @Test
    void testNewPairHasNoBlocks() {
        DocumentContentAnchorsPair documentContentAnchorsPair = new DocumentContentAnchorsPair(new DocumentContentAnchor(), null);

        assertTrue(documentContentAnchorsPair.getBlocks(DocumentContentAnchor.ContentPosition.ABOVE).isEmpty());
        assertTrue(documentContentAnchorsPair.getBlocks(DocumentContentAnchor.ContentPosition.BELOW).isEmpty());
        assertTrue(DocumentContentAnchorsPair.builder().build().getBlocksAbove().isEmpty());
    }

    @Test
    void testSetBlocksAbove() {
        DocumentContentAnchorsPair documentContentAnchorsPair = new DocumentContentAnchorsPair(new DocumentContentAnchor(), new DocumentContentAnchor());
        List<ContentBlockDiff> blocks = List.of(ContentBlockDiff.builder().index(1).kind(ContentBlockDiff.Kind.WIKI).leftDiff("left").rightDiff("right").build());

        documentContentAnchorsPair.setBlocks(DocumentContentAnchor.ContentPosition.ABOVE, blocks);

        assertSame(blocks, documentContentAnchorsPair.getBlocksAbove());
        assertSame(blocks, documentContentAnchorsPair.getBlocks(DocumentContentAnchor.ContentPosition.ABOVE));
        assertTrue(documentContentAnchorsPair.getBlocksBelow().isEmpty());
    }

    @Test
    void testSetBlocksBelow() {
        DocumentContentAnchorsPair documentContentAnchorsPair = new DocumentContentAnchorsPair(new DocumentContentAnchor(), new DocumentContentAnchor());
        List<ContentBlockDiff> blocks = List.of(ContentBlockDiff.builder().index(0).kind(ContentBlockDiff.Kind.TEXT).build());

        documentContentAnchorsPair.setBlocks(DocumentContentAnchor.ContentPosition.BELOW, blocks);

        assertSame(blocks, documentContentAnchorsPair.getBlocks(DocumentContentAnchor.ContentPosition.BELOW));
        assertEquals(0, documentContentAnchorsPair.getBlocksAbove().size());
    }
}
