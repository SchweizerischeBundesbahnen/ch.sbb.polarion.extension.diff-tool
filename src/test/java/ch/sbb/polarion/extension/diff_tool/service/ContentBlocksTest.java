package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.ContentBlockDiff;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static ch.sbb.polarion.extension.diff_tool.rest.model.diff.ContentBlockDiff.Kind.TEXT;
import static ch.sbb.polarion.extension.diff_tool.rest.model.diff.ContentBlockDiff.Kind.WIKI;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentBlocksTest {

    /**
     * The region below EL-3890 of a page written by Polarion: two paragraphs, two wiki blocks, an empty paragraph.
     */
    private static final String POLARION_REGION = """
            <p id="polarion_4"><span style="font-style: italic;">This document is configured to showcase the PDF Export Watermark feature.</span></p>
            <p id="polarion_8"><span style="font-style: normal;">Added paragraph</span></p>
            <div id="polarion_editor_html_block1" class="polarion-dle-wiki-block">
              <div id="polarion_editor_html_block_content" contentEditable="false"></div><pre id="polarion_editor_html_block_source" class="polarion-dle-wiki-block-source" contentEditable="false">* Item 1
            ** Item 2</pre>
            </div>
            <div id="polarion_editor_html_block2" class="polarion-dle-wiki-block">
              <div id="polarion_editor_html_block_content" contentEditable="false"></div><pre id="polarion_editor_html_block_source" class="polarion-dle-wiki-block-source" contentEditable="false">{workitems: status:inprogress | top=2}</pre>
            </div>
            <p id="polarion_9"></p>
            """;

    private static List<Element> elements(String html) {
        return new ArrayList<>(Jsoup.parseBodyFragment(html).body().children());
    }

    private static String wiki(String id, String source) {
        return "<div id=\"%s\" class=\"polarion-dle-wiki-block\"><div id=\"polarion_editor_html_block_content\"></div><pre class=\"polarion-dle-wiki-block-source\">%s</pre></div>"
                .formatted(id, source);
    }

    private static String ids(List<Element> elements) {
        return String.join(",", elements.stream().map(Element::id).toList());
    }

    private static void assertPair(ContentBlocks.BlocksPair pair, ContentBlockDiff.Kind kind, String leftIds, String rightIds) {
        assertEquals(kind, pair.kind());
        assertEquals(leftIds, ids(pair.left()));
        assertEquals(rightIds, ids(pair.right()));
    }

    @Test
    void testSplitPolarionRegion() {
        List<ContentBlocks.Block> blocks = ContentBlocks.split(elements(POLARION_REGION));

        assertEquals(4, blocks.size());
        assertEquals(TEXT, blocks.get(0).kind());
        assertEquals("polarion_4,polarion_8", ids(blocks.get(0).elements()));
        assertEquals(WIKI, blocks.get(1).kind());
        assertEquals("polarion_editor_html_block1", ids(blocks.get(1).elements()));
        assertEquals(WIKI, blocks.get(2).kind());
        assertEquals("polarion_editor_html_block2", ids(blocks.get(2).elements()));
        assertEquals(TEXT, blocks.get(3).kind());
        assertEquals("polarion_9", ids(blocks.get(3).elements()));
    }

    @Test
    void testRegionWithoutWikiBlocksIsOneTextBlock() {
        List<ContentBlocks.Block> blocks = ContentBlocks.split(elements("<p id=\"a\">A</p><ul id=\"b\"><li>B</li></ul><div id=\"polarion_wiki macro name=toc\"></div>"));

        assertEquals(1, blocks.size());
        assertEquals(TEXT, blocks.get(0).kind());
        assertEquals(3, blocks.get(0).elements().size());
    }

    @Test
    void testEmptyRegionHasNoBlocks() {
        assertTrue(ContentBlocks.split(List.of()).isEmpty());
        assertTrue(ContentBlocks.align(List.of(), List.of()).isEmpty());
    }

    @Test
    void testSameRegionsArePairedBlockByBlock() {
        List<ContentBlocks.BlocksPair> pairs = ContentBlocks.align(elements(POLARION_REGION), elements(POLARION_REGION));

        assertEquals(4, pairs.size());
        assertPair(pairs.get(0), TEXT, "polarion_4,polarion_8", "polarion_4,polarion_8");
        assertPair(pairs.get(1), WIKI, "polarion_editor_html_block1", "polarion_editor_html_block1");
        assertPair(pairs.get(2), WIKI, "polarion_editor_html_block2", "polarion_editor_html_block2");
        assertPair(pairs.get(3), TEXT, "polarion_9", "polarion_9");
    }

    @Test
    void testWikiBlocksArePairedByTheirSourceNotByTheirId() {
        List<ContentBlocks.BlocksPair> pairs = ContentBlocks.align(
                elements(wiki("l1", "one") + wiki("l2", "two")),
                elements(wiki("r1", "zero") + wiki("r2", "one") + wiki("r3", "two")));

        assertEquals(3, pairs.size());
        assertPair(pairs.get(0), WIKI, "", "r1");
        assertPair(pairs.get(1), WIKI, "l1", "r2");
        assertPair(pairs.get(2), WIKI, "l2", "r3");
    }

    @Test
    void testChangedWikiBlocksArePairedInOrder() {
        List<ContentBlocks.BlocksPair> pairs = ContentBlocks.align(
                elements("<p id=\"l1\">A</p>" + wiki("lw1", "one") + wiki("lw2", "two") + "<p id=\"l2\">B</p>"),
                elements("<p id=\"r1\">A</p>" + wiki("rw1", "one, changed") + "<p id=\"r2\">B</p>"));

        assertEquals(4, pairs.size());
        assertPair(pairs.get(0), TEXT, "l1", "r1");
        assertPair(pairs.get(1), WIKI, "lw1", "rw1");
        assertPair(pairs.get(2), WIKI, "lw2", "");
        assertPair(pairs.get(3), TEXT, "l2", "r2");
    }

    @Test
    void testAWikiBlockOnOneSideSplitsTheTextOfTheOtherSide() {
        List<ContentBlocks.BlocksPair> pairs = ContentBlocks.align(
                elements("<p id=\"l1\">A</p><p id=\"l2\">B</p><p id=\"l3\">C</p>"),
                elements("<p id=\"r1\">A</p>" + wiki("rw", "one") + "<p id=\"r2\">B</p><p id=\"r3\">C</p>"));

        assertEquals(3, pairs.size());
        assertPair(pairs.get(0), TEXT, "l1", "r1");
        assertPair(pairs.get(1), WIKI, "", "rw");
        assertPair(pairs.get(2), TEXT, "l2,l3", "r2,r3");
    }

    @Test
    void testChangedTextStaysWithTheTextBeforeIt() {
        List<ContentBlocks.BlocksPair> pairs = ContentBlocks.align(
                elements("<p id=\"l1\">A</p>" + wiki("lw", "one") + "<p id=\"l2\">C</p>"),
                elements("<p id=\"r1\">A</p><p id=\"r2\">B, changed</p><p id=\"r3\">C</p>"));

        assertEquals(3, pairs.size());
        assertPair(pairs.get(0), TEXT, "l1", "r1,r2");
        assertPair(pairs.get(1), WIKI, "lw", "");
        assertPair(pairs.get(2), TEXT, "l2", "r3");
    }

    @Test
    void testTextWhichMatchesNothingGoesToTheFirstTextOfTheOtherSide() {
        List<ContentBlocks.BlocksPair> pairs = ContentBlocks.align(
                elements(wiki("lw", "one") + "<p id=\"l1\">B</p>"),
                elements("<p id=\"r1\">X</p><p id=\"r2\">Y</p>"));

        assertEquals(2, pairs.size());
        assertPair(pairs.get(0), WIKI, "lw", "");
        assertPair(pairs.get(1), TEXT, "l1", "r1,r2");
    }

    @Test
    void testTextBeforeTheFirstMatchGoesWithIt() {
        List<List<Element>> slots = List.of(elements("<p id=\"s1\">A</p>"), elements("<p id=\"s2\">B</p>"));

        List<List<Element>> parts = ContentBlocks.splitAlong(elements("<p id=\"t1\">X</p><p id=\"t2\">B</p>"), slots);

        assertEquals("", ids(parts.get(0)));
        assertEquals("t1,t2", ids(parts.get(1)));
    }

    @Test
    void testKeysIgnoreIds() {
        Element left = elements("<p id=\"polarion_1\">A <span id=\"x\">B</span></p>").get(0);
        Element right = elements("<p id=\"polarion_7\">A  <span id=\"y\">B</span></p>").get(0);
        assertEquals(ContentBlocks.elementKey(left), ContentBlocks.elementKey(right));

        Element leftWiki = elements(wiki("polarion_editor_html_block1", "* one")).get(0);
        Element rightWiki = elements(wiki("polarion_editor_html_block5", "* one")).get(0);
        assertEquals(ContentBlocks.wikiKey(leftWiki), ContentBlocks.wikiKey(rightWiki));
    }

    @Test
    void testWikiKeyOfABlockWithoutSourceIsItsText() {
        Element wiki = elements("<div class=\"polarion-dle-wiki-block\">plain</div>").get(0);
        assertEquals("plain", ContentBlocks.wikiKey(wiki));
    }

    @Test
    void testHtmlJoinsTheBlockElements() {
        ContentBlocks.BlocksPair pair = ContentBlocks.align(elements("<p>A</p><p>B</p>"), List.of()).get(0);
        assertEquals("<p>A</p><p>B</p>", pair.leftHtml());
        assertEquals("", pair.rightHtml());
    }

    private static String matches(List<int[]> matches) {
        return String.join(" ", matches.stream().map(match -> match[0] + ":" + match[1]).toList());
    }

    @Test
    void testLcsMatchesEqualHeadsAndTailsAroundTheRest() {
        List<int[]> matches = ContentBlocks.lcs(List.of("a", "b", "x", "c", "d"), List.of("a", "b", "c", "y", "d"));

        assertEquals("0:0 1:1 3:2 4:4", matches(matches));
    }

    @Test
    void testLcsOfEmptyLists() {
        assertTrue(ContentBlocks.lcs(List.of(), List.of("a")).isEmpty());
        assertEquals("0:0", matches(ContentBlocks.lcs(List.of("a"), List.of("a"))));
    }

    @Test
    void testLcsMatchesGreedilyWhatIsTooBigForATable() {
        List<String> left = List.of("h", "x", "a", "b", "c", "t");
        List<String> right = List.of("h", "a", "y", "b", "x", "c", "t");

        // between the equal head (h) and tail (c, t), 3 x 4 cells: a table finds (a, b), the greedy match takes x first
        assertEquals("0:0 2:1 3:3 4:5 5:6", matches(ContentBlocks.lcs(left, right, 12)));
        assertEquals("0:0 1:4 4:5 5:6", matches(ContentBlocks.lcs(left, right, 11)));
    }

    @Test
    void testALongRegionWithOneWikiBlockAddedIsSplitWithoutATable() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 20_000; i++) {
            text.append("<p id=\"p").append(i).append("\">Paragraph ").append(i).append("</p>");
        }
        List<Element> left = elements(text.toString());
        List<Element> right = elements(text.substring(0, text.indexOf("<p id=\"p10000\"")) + wiki("w", "one") + text.substring(text.indexOf("<p id=\"p10000\"")));

        List<ContentBlocks.BlocksPair> pairs = ContentBlocks.align(left, right);

        assertEquals(3, pairs.size());
        assertEquals(10_000, pairs.get(0).left().size());
        assertEquals(10_000, pairs.get(0).right().size());
        assertPair(pairs.get(1), WIKI, "", "w");
        assertEquals(10_000, pairs.get(2).right().size());
    }
}
