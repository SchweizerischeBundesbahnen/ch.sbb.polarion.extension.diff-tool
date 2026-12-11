package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.ContentBlockDiff;
import lombok.experimental.UtilityClass;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.VisibleForTesting;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Splits a content region of a document page into blocks, and pairs the blocks of two regions.
 * <p>
 * A content region is the text between two anchors (headings and work items). Its blocks are the wiki blocks it
 * holds, each a block of its own, and the runs of text between them. A region without wiki blocks is one text block.
 * <p>
 * The diff and the merge of document content both pair the blocks of a region with this class, on the same raw
 * elements of the same pages. The position of a pair in the result therefore names the same block in both calls.
 */
@UtilityClass
class ContentBlocks {

    static final String WIKI_BLOCK_CLASS = "polarion-dle-wiki-block";
    private static final String WIKI_BLOCK_SOURCE_SELECTOR = "pre.polarion-dle-wiki-block-source";
    /** At most 4 MB of lengths for one comparison; a region with more elements to compare is matched greedily. */
    private static final long MAX_LCS_TABLE_CELLS = 1_000_000;

    record Block(@NotNull ContentBlockDiff.Kind kind, @NotNull List<Element> elements) {
    }

    /**
     * Two blocks paired with each other. One side is empty when the block is in one region only.
     */
    record BlocksPair(@NotNull ContentBlockDiff.Kind kind, @NotNull List<Element> left, @NotNull List<Element> right) {

        @NotNull
        String leftHtml() {
            return html(left);
        }

        @NotNull
        String rightHtml() {
            return html(right);
        }
    }

    @NotNull
    String html(@NotNull List<Element> elements) {
        return elements.stream().map(Element::outerHtml).collect(Collectors.joining());
    }

    boolean isWikiBlock(@NotNull Element element) {
        return element.hasClass(WIKI_BLOCK_CLASS);
    }

    /**
     * Splits the top-level elements of a region into blocks: one block per wiki block, one text block per run of
     * other elements.
     */
    @NotNull
    List<Block> split(@NotNull List<Element> elements) {
        List<Block> blocks = new ArrayList<>();
        List<Element> text = new ArrayList<>();
        for (Element element : elements) {
            if (isWikiBlock(element)) {
                if (!text.isEmpty()) {
                    blocks.add(new Block(ContentBlockDiff.Kind.TEXT, text));
                    text = new ArrayList<>();
                }
                blocks.add(new Block(ContentBlockDiff.Kind.WIKI, List.of(element)));
            } else {
                text.add(element);
            }
        }
        if (!text.isEmpty()) {
            blocks.add(new Block(ContentBlockDiff.Kind.TEXT, text));
        }
        return blocks;
    }

    /**
     * Pairs the blocks of two regions, in document order.
     * <ol>
     *     <li>Wiki blocks with the same wiki source are paired (longest common subsequence).</li>
     *     <li>Between two such pairs, the remaining wiki blocks are paired in order. Extra ones stay unpaired.</li>
     *     <li>Between two paired wiki blocks, each side holds at most one text block: they are paired.</li>
     *     <li>An unpaired wiki block splits the text of the other side, at the point where its elements match.</li>
     * </ol>
     */
    @NotNull
    List<BlocksPair> align(@NotNull List<Element> leftElements, @NotNull List<Element> rightElements) {
        List<Block> leftBlocks = split(leftElements);
        List<Block> rightBlocks = split(rightElements);

        List<BlocksPair> result = new ArrayList<>();
        int leftFrom = 0;
        int rightFrom = 0;
        for (int[] wikiPair : pairWikiBlocks(leftBlocks, rightBlocks)) {
            alignGap(leftBlocks.subList(leftFrom, wikiPair[0]), rightBlocks.subList(rightFrom, wikiPair[1]), result);
            result.add(new BlocksPair(ContentBlockDiff.Kind.WIKI, leftBlocks.get(wikiPair[0]).elements(), rightBlocks.get(wikiPair[1]).elements()));
            leftFrom = wikiPair[0] + 1;
            rightFrom = wikiPair[1] + 1;
        }
        alignGap(leftBlocks.subList(leftFrom, leftBlocks.size()), rightBlocks.subList(rightFrom, rightBlocks.size()), result);
        return result;
    }

    /**
     * Indices of the paired wiki blocks among the blocks of both sides, in document order.
     */
    private List<int[]> pairWikiBlocks(@NotNull List<Block> leftBlocks, @NotNull List<Block> rightBlocks) {
        List<Integer> leftWikis = wikiIndices(leftBlocks);
        List<Integer> rightWikis = wikiIndices(rightBlocks);
        List<String> leftKeys = leftWikis.stream().map(index -> wikiKey(leftBlocks.get(index).elements().get(0))).toList();
        List<String> rightKeys = rightWikis.stream().map(index -> wikiKey(rightBlocks.get(index).elements().get(0))).toList();

        List<int[]> equalPairs = new ArrayList<>(lcs(leftKeys, rightKeys));
        equalPairs.add(new int[]{leftWikis.size(), rightWikis.size()});

        List<int[]> result = new ArrayList<>();
        int previousLeft = -1;
        int previousRight = -1;
        for (int[] equalPair : equalPairs) {
            int modified = Math.min(equalPair[0] - previousLeft - 1, equalPair[1] - previousRight - 1);
            for (int i = 1; i <= modified; i++) {
                result.add(new int[]{leftWikis.get(previousLeft + i), rightWikis.get(previousRight + i)});
            }
            if (equalPair[0] < leftWikis.size()) {
                result.add(new int[]{leftWikis.get(equalPair[0]), rightWikis.get(equalPair[1])});
            }
            previousLeft = equalPair[0];
            previousRight = equalPair[1];
        }
        return result;
    }

    /**
     * Pairs the blocks between two paired wiki blocks. Only one side of such a gap can hold wiki blocks: those are
     * unpaired, and they split the text of the other side.
     */
    private void alignGap(@NotNull List<Block> left, @NotNull List<Block> right, @NotNull List<BlocksPair> result) {
        boolean wikisOnLeft = left.stream().anyMatch(block -> block.kind() == ContentBlockDiff.Kind.WIKI);
        List<Block> withWikis = wikisOnLeft ? left : right;
        List<Block> wikis = withWikis.stream().filter(block -> block.kind() == ContentBlockDiff.Kind.WIKI).toList();
        List<List<Element>> slots = textAroundWikis(withWikis);

        List<Element> otherText = (wikisOnLeft ? right : left).stream().flatMap(block -> block.elements().stream()).toList();
        List<List<Element>> parts = splitAlong(otherText, slots);

        for (int i = 0; i < slots.size(); i++) {
            List<Element> withWikisText = slots.get(i);
            List<Element> otherPart = parts.get(i);
            if (!withWikisText.isEmpty() || !otherPart.isEmpty()) {
                result.add(oriented(ContentBlockDiff.Kind.TEXT, withWikisText, otherPart, wikisOnLeft));
            }
            if (i < wikis.size()) {
                result.add(oriented(ContentBlockDiff.Kind.WIKI, wikis.get(i).elements(), List.of(), wikisOnLeft));
            }
        }
    }

    /**
     * Collects the text before, between and after the wiki blocks: one slot more than there are wiki blocks.
     */
    private List<List<Element>> textAroundWikis(@NotNull List<Block> blocks) {
        List<List<Element>> slots = new ArrayList<>();
        List<Element> slot = new ArrayList<>();
        for (Block block : blocks) {
            if (block.kind() == ContentBlockDiff.Kind.WIKI) {
                slots.add(slot);
                slot = new ArrayList<>();
            } else {
                slot.addAll(block.elements());
            }
        }
        slots.add(slot);
        return slots;
    }

    /**
     * Makes a pair from the side with wiki blocks and the other side, in left/right order.
     */
    private BlocksPair oriented(@NotNull ContentBlockDiff.Kind kind, @NotNull List<Element> withWikis, @NotNull List<Element> other, boolean wikisOnLeft) {
        return wikisOnLeft ? new BlocksPair(kind, withWikis, other) : new BlocksPair(kind, other, withWikis);
    }

    /**
     * Cuts text into as many parts as there are slots, keeping its order. An element equal to an element of a slot
     * goes into that slot's part. An element which matches nothing stays with the element before it.
     */
    @VisibleForTesting
    @NotNull
    List<List<Element>> splitAlong(@NotNull List<Element> text, @NotNull List<List<Element>> slots) {
        List<List<Element>> parts = new ArrayList<>();
        slots.forEach(slot -> parts.add(new ArrayList<>()));
        if (slots.size() == 1) {
            parts.get(0).addAll(text);
            return parts;
        }

        List<String> slotKeys = new ArrayList<>();
        List<Integer> slotOfKey = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            for (Element element : slots.get(i)) {
                slotKeys.add(elementKey(element));
                slotOfKey.add(i);
            }
        }
        int[] slotOfElement = new int[text.size()];
        Arrays.fill(slotOfElement, -1);
        for (int[] match : lcs(text.stream().map(ContentBlocks::elementKey).toList(), slotKeys)) {
            slotOfElement[match[0]] = slotOfKey.get(match[1]);
        }

        int current = Arrays.stream(slotOfElement).filter(slot -> slot >= 0).findFirst().orElse(firstNonEmpty(slots));
        for (int i = 0; i < text.size(); i++) {
            if (slotOfElement[i] >= 0) {
                current = slotOfElement[i];
            }
            parts.get(current).add(text.get(i));
        }
        return parts;
    }

    private int firstNonEmpty(@NotNull List<List<Element>> slots) {
        for (int i = 0; i < slots.size(); i++) {
            if (!slots.get(i).isEmpty()) {
                return i;
            }
        }
        return 0;
    }

    private List<Integer> wikiIndices(@NotNull List<Block> blocks) {
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < blocks.size(); i++) {
            if (blocks.get(i).kind() == ContentBlockDiff.Kind.WIKI) {
                indices.add(i);
            }
        }
        return indices;
    }

    /**
     * The wiki source of a wiki block. The ID of a wiki block is its position on the page, so it is not compared.
     */
    @VisibleForTesting
    @NotNull
    String wikiKey(@NotNull Element wikiBlock) {
        Element source = wikiBlock.selectFirst(WIKI_BLOCK_SOURCE_SELECTOR);
        return StringUtils.normalizeSpace((source != null ? source : wikiBlock).wholeText());
    }

    /**
     * An element without its IDs: Polarion numbers the paragraphs of each page on its own.
     */
    @VisibleForTesting
    @NotNull
    String elementKey(@NotNull Element element) {
        Element copy = element.clone();
        copy.select("[id]").removeAttr("id");
        return StringUtils.normalizeSpace(copy.outerHtml());
    }

    /**
     * Longest common subsequence of two lists, as pairs of indices in ascending order.
     * <p>
     * Equal heads and tails are matched first, without a table. What is left between them is matched with a table
     * of lengths if it holds at most {@link #MAX_LCS_TABLE_CELLS} cells, else greedily (see {@link #greedyMatches}).
     */
    @VisibleForTesting
    @NotNull
    List<int[]> lcs(@NotNull List<String> left, @NotNull List<String> right) {
        return lcs(left, right, MAX_LCS_TABLE_CELLS);
    }

    @VisibleForTesting
    @NotNull
    List<int[]> lcs(@NotNull List<String> left, @NotNull List<String> right, long maxTableCells) {
        int prefix = 0;
        while (prefix < left.size() && prefix < right.size() && left.get(prefix).equals(right.get(prefix))) {
            prefix++;
        }
        int suffix = 0;
        while (suffix < left.size() - prefix && suffix < right.size() - prefix
                && left.get(left.size() - 1 - suffix).equals(right.get(right.size() - 1 - suffix))) {
            suffix++;
        }

        List<int[]> result = new ArrayList<>();
        for (int i = 0; i < prefix; i++) {
            result.add(new int[]{i, i});
        }
        List<String> leftMiddle = left.subList(prefix, left.size() - suffix);
        List<String> rightMiddle = right.subList(prefix, right.size() - suffix);
        List<int[]> middleMatches = (long) leftMiddle.size() * rightMiddle.size() <= maxTableCells
                ? tableMatches(leftMiddle, rightMiddle)
                : greedyMatches(leftMiddle, rightMiddle);
        for (int[] match : middleMatches) {
            result.add(new int[]{match[0] + prefix, match[1] + prefix});
        }
        for (int i = 0; i < suffix; i++) {
            result.add(new int[]{left.size() - suffix + i, right.size() - suffix + i});
        }
        return result;
    }

    /**
     * The exact longest common subsequence, from a table of lengths: memory grows with the product of both sizes.
     */
    private List<int[]> tableMatches(@NotNull List<String> left, @NotNull List<String> right) {
        if (left.isEmpty() || right.isEmpty()) {
            return Collections.emptyList();
        }
        int[][] lengths = new int[left.size() + 1][right.size() + 1];
        for (int i = left.size() - 1; i >= 0; i--) {
            for (int j = right.size() - 1; j >= 0; j--) {
                lengths[i][j] = left.get(i).equals(right.get(j))
                        ? lengths[i + 1][j + 1] + 1
                        : Math.max(lengths[i + 1][j], lengths[i][j + 1]);
            }
        }
        List<int[]> result = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < left.size() && j < right.size()) {
            if (left.get(i).equals(right.get(j))) {
                result.add(new int[]{i, j});
                i++;
                j++;
            } else if (lengths[i + 1][j] >= lengths[i][j + 1]) {
                i++;
            } else {
                j++;
            }
        }
        return result;
    }

    /**
     * A common subsequence, not always the longest: each left item is matched to the first equal right item after
     * the last match. Memory grows with the sizes of the lists, not with their product.
     */
    private List<int[]> greedyMatches(@NotNull List<String> left, @NotNull List<String> right) {
        Map<String, List<Integer>> rightPositions = new HashMap<>();
        for (int j = 0; j < right.size(); j++) {
            rightPositions.computeIfAbsent(right.get(j), key -> new ArrayList<>()).add(j);
        }
        List<int[]> result = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < left.size(); i++) {
            List<Integer> positions = rightPositions.get(left.get(i));
            if (positions == null) {
                continue;
            }
            int found = Collections.binarySearch(positions, next);
            int index = found >= 0 ? found : -found - 1;
            if (index < positions.size()) {
                result.add(new int[]{i, positions.get(index)});
                next = positions.get(index) + 1;
            }
        }
        return result;
    }
}
