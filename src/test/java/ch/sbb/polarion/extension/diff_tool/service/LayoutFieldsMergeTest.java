package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutFieldsMergeTest {

    private static final String START = "fieldsAtStart";
    private static final String END = "fieldsAtEnd";
    private static final String SIDEBAR = "sidebarWorkItemFields";
    private static final Set<String> LINKED = Set.of(START, END);

    @Test
    void testNothingSelectedKeepsTheTarget() {
        assertEquals(Map.of(END, "status,linkedWorkItems,severity"), merge(lists(END, "status,severity,linkedWorkItems"), lists(END, "status,linkedWorkItems,severity"), Set.of()));
    }

    @Test
    void testAddedFieldGoesAfterTheFieldBeforeItInTheSource() {
        assertEquals(Map.of(END, "status,severity,linkedWorkItems,initialEstimate,plannedIn"),
                merge(lists(END, "status,severity,linkedWorkItems,initialEstimate"), lists(END, "status,linkedWorkItems,initialEstimate,plannedIn"), Set.of("fieldsAtEnd/severity")));
    }

    @Test
    void testAddedFieldWithoutAFieldBeforeItGoesToTheStart() {
        assertEquals(Map.of(END, "id,x,status"), merge(lists(END, "id,status"), lists(END, "x,status"), Set.of("fieldsAtEnd/id")));
    }

    @Test
    void testAddedFieldsKeepTheirOrder() {
        assertEquals(Map.of(END, "status,a,b,c"), merge(lists(END, "status,a,b,c"), lists(END, "status"), Set.of("fieldsAtEnd/a", "fieldsAtEnd/b", "fieldsAtEnd/c")));
    }

    @Test
    void testAnUnselectedAddedFieldIsNoAnchor() {
        assertEquals(Map.of(END, "status,b,x"), merge(lists(END, "status,a,b"), lists(END, "status,x"), Set.of("fieldsAtEnd/b")));
    }

    @Test
    void testMovedFieldIsTakenFromItsTargetPlace() {
        assertEquals(Map.of(END, "status,severity,linkedWorkItems,initialEstimate"),
                merge(lists(END, "status,severity,linkedWorkItems,initialEstimate"), lists(END, "status,linkedWorkItems,initialEstimate,severity"), Set.of("fieldsAtEnd/severity")));
    }

    @Test
    void testAnUnselectedMovedFieldIsNoAnchor() {
        // a is moved and stays where the target has it, so b goes after status
        assertEquals(Map.of(END, "status,b,x,y,a"), merge(lists(END, "status,a,b,x,y"), lists(END, "status,x,y,a"), Set.of("fieldsAtEnd/b")));
    }

    @Test
    void testModifiedFieldIsReplacedInPlace() {
        LayoutFieldsMerge.Result result = LayoutFieldsMerge.merge(align(lists(END, "a,b as text,c"), lists(END, "a,c,b")), Set.of());
        assertEquals("a,c,b", join(result.lists().get(END)));

        assertEquals(Map.of(END, "status as text,severity"), merge(lists(END, "status as text,severity"), lists(END, "status,severity"), Set.of("fieldsAtEnd/status")));
    }

    @Test
    void testRemovedFieldIsTakenOut() {
        assertEquals(Map.of(END, "status"), merge(lists(END, "status"), lists(END, "status,plannedIn"), Set.of("fieldsAtEnd/plannedIn")));
    }

    @Test
    void testFieldIsMovedBetweenLinkedLists() {
        assertEquals(Map.of(START, "id", END, "severity,status"), merge(lists(START, "", END, "severity,status"), lists(START, "id,status", END, "severity"), Set.of("fieldsAtEnd/status")));
    }

    @Test
    void testSecondOccurrenceOfAField() {
        assertEquals(Map.of(END, "status,severity"), merge(lists(END, "status,severity"), lists(END, "status,severity,status"), Set.of("fieldsAtEnd/status#2")));
    }

    @Test
    void testEntriesTakenFromTheSourceAndUnknownKeys() {
        LayoutFieldsMerge.Result result = LayoutFieldsMerge.merge(align(lists(END, "a as text,b,c"), lists(END, "a,c")),
                Set.of("fieldsAtEnd/a", "fieldsAtEnd/b", "fieldsAtEnd/c", "fieldsAtEnd/z"));

        assertEquals(List.of("a as text", "b"), result.takenFromSource().stream().map(LayoutFieldToken::token).toList());
        assertEquals(Set.of("fieldsAtEnd/c", "fieldsAtEnd/z"), result.unknownKeys());
    }

    /**
     * Whatever the lists: with every difference selected the target becomes the source, with none it stays as it is.
     */
    @Test
    void testEverythingSelectedMakesTheTargetEqualToTheSource() {
        Random random = new Random(7);
        for (int run = 0; run < 1000; run++) {
            Map<String, String> source = lists(START, randomList(random), END, randomList(random), SIDEBAR, randomList(random));
            Map<String, String> target = lists(START, randomList(random), END, randomList(random), SIDEBAR, randomList(random));
            Map<String, List<LayoutFieldAlignment.Row>> rows = align(source, target);
            Set<String> allKeys = rows.values().stream().flatMap(List::stream)
                    .filter(row -> row.status() != LayoutDiffStatus.SAME).map(LayoutFieldAlignment.Row::key).collect(Collectors.toSet());

            Map<String, String> everything = joined(LayoutFieldsMerge.merge(rows, allKeys));
            Map<String, String> nothing = joined(LayoutFieldsMerge.merge(rows, Set.of()));

            assertEquals(source, everything, () -> "source %s, target %s".formatted(source, target));
            assertEquals(target, nothing, () -> "source %s, target %s".formatted(source, target));
        }
    }

    /**
     * A merge into the left document applies the differences of the diff, which aligned the left document against the
     * right one: of two swapped fields, the one which that diff moved.
     */
    @Test
    void testMirroredRowsMergeIntoTheLeftDocument() {
        Map<String, List<LayoutFieldAlignment.Row>> rows = LayoutFieldAlignment.mirror(align(lists(END, "status,severity"), lists(END, "severity,status")));

        assertEquals(Map.of(END, "severity,status"), joined(LayoutFieldsMerge.merge(rows, Set.of("fieldsAtEnd/severity"))));
        assertEquals(Set.of("fieldsAtEnd/status"), LayoutFieldsMerge.merge(rows, Set.of("fieldsAtEnd/status")).unknownKeys());
    }

    @Test
    void testEverythingSelectedOfMirroredRowsMakesTheLeftDocumentEqualToTheRightOne() {
        Random random = new Random(13);
        for (int run = 0; run < 1000; run++) {
            Map<String, String> left = lists(START, randomList(random), END, randomList(random), SIDEBAR, randomList(random));
            Map<String, String> right = lists(START, randomList(random), END, randomList(random), SIDEBAR, randomList(random));
            Map<String, List<LayoutFieldAlignment.Row>> rows = LayoutFieldAlignment.mirror(align(left, right));
            Set<String> allKeys = rows.values().stream().flatMap(List::stream)
                    .filter(row -> row.status() != LayoutDiffStatus.SAME).map(LayoutFieldAlignment.Row::key).collect(Collectors.toSet());

            assertEquals(right, joined(LayoutFieldsMerge.merge(rows, allKeys)), () -> "left %s, right %s".formatted(left, right));
            assertEquals(left, joined(LayoutFieldsMerge.merge(rows, Set.of())), () -> "left %s, right %s".formatted(left, right));
        }
    }

    /**
     * Whatever the lists: merging one difference leaves every other entry of the target in its order.
     */
    @Test
    void testOneSelectedDifferenceLeavesTheOtherFieldsInOrder() {
        Random random = new Random(11);
        for (int run = 0; run < 1000; run++) {
            Map<String, String> source = lists(END, randomList(random));
            Map<String, String> target = lists(END, randomList(random));
            Map<String, List<LayoutFieldAlignment.Row>> rows = align(source, target);
            for (LayoutFieldAlignment.Row row : rows.get(END)) {
                List<String> others = new ArrayList<>(LayoutFieldToken.parseList(target.get(END)).stream().map(LayoutFieldToken::token).toList());
                rows.get(END).stream()
                        .filter(other -> other.key().equals(row.key()) && other.right() != null)
                        .findFirst()
                        .ifPresent(other -> others.remove(other.rightPosition().intValue()));

                List<String> merged = LayoutFieldsMerge.merge(rows, Set.of(row.key())).lists().get(END).stream().map(LayoutFieldToken::token).toList();

                assertTrue(isSubsequence(others, merged), () -> "source %s, target %s, merged %s".formatted(source, target, merged));
            }
        }
    }

    private static boolean isSubsequence(List<String> expected, List<String> actual) {
        int matched = 0;
        for (String entry : actual) {
            if (matched < expected.size() && expected.get(matched).equals(entry)) {
                matched++;
            }
        }
        return matched == expected.size();
    }

    private static String randomList(Random random) {
        List<String> fields = List.of("a", "b", "c", "d", "e", "f as text");
        List<String> list = new ArrayList<>();
        int size = random.nextInt(6);
        for (int i = 0; i < size; i++) {
            String field = fields.get(random.nextInt(fields.size()));
            list.add(random.nextInt(4) == 0 ? field.split(" ")[0] + " as image" : field);
        }
        return String.join(",", list);
    }

    private static Map<String, String> merge(Map<String, String> source, Map<String, String> target, Set<String> selectedKeys) {
        Map<String, String> merged = joined(LayoutFieldsMerge.merge(align(source, target), selectedKeys));
        merged.values().removeIf(String::isEmpty);
        return merged;
    }

    private static Map<String, List<LayoutFieldAlignment.Row>> align(Map<String, String> source, Map<String, String> target) {
        return LayoutFieldAlignment.align(parsed(source), parsed(target), LINKED);
    }

    private static Map<String, List<LayoutFieldToken>> parsed(Map<String, String> lists) {
        Map<String, List<LayoutFieldToken>> parsed = new LinkedHashMap<>();
        lists.forEach((list, fields) -> parsed.put(list, LayoutFieldToken.parseList(fields)));
        return parsed;
    }

    private static Map<String, String> joined(LayoutFieldsMerge.Result result) {
        Map<String, String> joined = new LinkedHashMap<>();
        result.lists().forEach((list, tokens) -> joined.put(list, join(tokens)));
        return joined;
    }

    private static String join(List<LayoutFieldToken> tokens) {
        return tokens.stream().map(LayoutFieldToken::token).collect(Collectors.joining(","));
    }

    private static Map<String, String> lists(String... listsAndFields) {
        Map<String, String> lists = new LinkedHashMap<>();
        for (int i = 0; i + 1 < listsAndFields.length; i += 2) {
            lists.put(listsAndFields[i], listsAndFields[i + 1]);
        }
        return lists;
    }
}
