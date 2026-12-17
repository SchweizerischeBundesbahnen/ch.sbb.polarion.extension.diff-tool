package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus.ADDED;
import static ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus.MODIFIED;
import static ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus.MOVED;
import static ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus.REMOVED;
import static ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus.SAME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutFieldAlignmentTest {

    private static final String START = "fieldsAtStart";
    private static final String END = "fieldsAtEnd";
    private static final String SIDEBAR = "sidebarWorkItemFields";

    @Test
    void testAddedAndRemovedFieldsLeaveTheOthersMatched() {
        List<LayoutFieldAlignment.Row> rows = align("status,severity,linkedWorkItems,initialEstimate", "status,linkedWorkItems,initialEstimate,plannedIn");

        assertEquals(List.of("SAME status|status", "ADDED severity|", "SAME linkedWorkItems|linkedWorkItems",
                "SAME initialEstimate|initialEstimate", "REMOVED |plannedIn"), describe(rows));
        assertEquals(Arrays.asList(0, 1, 2, 3, null), rows.stream().map(LayoutFieldAlignment.Row::leftPosition).toList());
        assertEquals(Arrays.asList(0, null, 1, 2, 3), rows.stream().map(LayoutFieldAlignment.Row::rightPosition).toList());
        assertEquals(List.of("fieldsAtEnd/status", "fieldsAtEnd/severity", "fieldsAtEnd/linkedWorkItems", "fieldsAtEnd/initialEstimate",
                "fieldsAtEnd/plannedIn"), rows.stream().map(LayoutFieldAlignment.Row::key).toList());
    }

    @Test
    void testMovedFieldHasARowOnEachSide() {
        List<LayoutFieldAlignment.Row> rows = align("status,severity,linkedWorkItems,initialEstimate", "status,linkedWorkItems,initialEstimate,severity");

        assertEquals(List.of("SAME status|status", "MOVED severity|", "SAME linkedWorkItems|linkedWorkItems",
                "SAME initialEstimate|initialEstimate", "MOVED |severity"), describe(rows));
        LayoutFieldAlignment.Row from = rows.get(1);
        LayoutFieldAlignment.Row to = rows.get(4);
        assertEquals("fieldsAtEnd/severity", from.key());
        assertEquals(from.key(), to.key());
        assertEquals(1, from.leftPosition());
        assertEquals(3, from.rightPosition());
        assertEquals(1, to.leftPosition());
        assertEquals(3, to.rightPosition());
        assertNull(from.movedGroup());
        assertFalse(from.modified());
    }

    @Test
    void testMovedFieldMayBeModifiedToo() {
        List<LayoutFieldAlignment.Row> rows = align("status,severity", "severity as text,status");

        assertEquals(List.of("MOVED |severity", "SAME status|status", "MOVED severity|"), describe(rows));
        assertTrue(rows.get(0).modified());
        assertTrue(rows.get(2).modified());
    }

    @Test
    void testOfTwoSwappedFieldsTheLaterOneIsMoved() {
        List<LayoutFieldAlignment.Row> rows = align("status,severity", "severity,status");

        assertEquals(List.of("MOVED |severity", "SAME status|status", "MOVED severity|"), describe(rows));
    }

    @Test
    void testOnlyTheFieldsOutOfOrderAreMoved() {
        assertEquals(List.of("MOVED a|", "SAME b|b", "SAME c|c", "SAME d|d", "MOVED |a"), describe(align("a,b,c,d", "b,c,d,a")));
    }

    @Test
    void testChangedRenderStyleIsAModification() {
        List<LayoutFieldAlignment.Row> rows = align("status as text,linkedWorkItems:{a;b}", "status,linkedWorkItems:{b;a}");

        assertEquals(List.of("MODIFIED status|status", "SAME linkedWorkItems|linkedWorkItems"), describe(rows));
        assertTrue(rows.get(0).modified());
        assertFalse(rows.get(1).modified());
    }

    @Test
    void testFieldListedTwiceIsMatchedByOccurrence() {
        List<LayoutFieldAlignment.Row> rows = align("status,severity,status", "status,severity");

        assertEquals(List.of("SAME status|status", "SAME severity|severity", "ADDED status|"), describe(rows));
        assertEquals("fieldsAtEnd/status#2", rows.get(2).key());
    }

    @Test
    void testSourceFieldsComeBeforeTargetFieldsBetweenTwoMatchedOnes() {
        assertEquals(List.of("SAME a|a", "ADDED x|", "REMOVED |y", "SAME b|b"), describe(align("a,x,b", "a,y,b")));
    }

    @Test
    void testEmptyLists() {
        assertTrue(align("", "").isEmpty());
        assertEquals(List.of("ADDED a|", "ADDED b|"), describe(align("a,b", null)));
        assertEquals(List.of("REMOVED |a"), describe(align(null, "a")));
    }

    @Test
    void testFieldMovedBetweenLinkedLists() {
        Map<String, List<LayoutFieldAlignment.Row>> rows = LayoutFieldAlignment.align(
                lists(START, "id,status", END, ""), lists(START, "id", END, "severity,status as text"), Set.of(START, END));

        assertEquals(List.of("SAME id|id", "MOVED status|"), describe(rows.get(START)));
        assertEquals(List.of("REMOVED |severity", "MOVED |status"), describe(rows.get(END)));
        LayoutFieldAlignment.Row from = rows.get(START).get(1);
        LayoutFieldAlignment.Row to = rows.get(END).get(1);
        assertEquals("fieldsAtStart/status", from.key());
        assertEquals(from.key(), to.key());
        assertEquals(END, from.movedGroup());
        assertEquals(START, to.movedGroup());
        // Positions are where each document has the field: the source in the start, the target in the end
        assertEquals(1, from.leftPosition());
        assertEquals(1, from.rightPosition());
        assertEquals(1, to.leftPosition());
        assertEquals(1, to.rightPosition());
        assertTrue(from.modified());
        assertTrue(to.modified());
    }

    @Test
    void testFieldIsNotMovedToAListWhichIsNotLinked() {
        Map<String, List<LayoutFieldAlignment.Row>> rows = LayoutFieldAlignment.align(
                lists(START, "status", SIDEBAR, ""), lists(START, "", SIDEBAR, "status"), Set.of(START, END));

        assertEquals(List.of("ADDED status|"), describe(rows.get(START)));
        assertEquals(List.of("REMOVED |status"), describe(rows.get(SIDEBAR)));
    }

    @Test
    void testListOnlyTheTargetHasIsAligned() {
        Map<String, List<LayoutFieldAlignment.Row>> rows = LayoutFieldAlignment.align(lists(START, "id"), lists(SIDEBAR, "status"), Set.of());

        assertEquals(List.of(START, SIDEBAR), List.copyOf(rows.keySet()));
        assertEquals(List.of("REMOVED |status"), describe(rows.get(SIDEBAR)));
    }

    /**
     * Whatever the lists: every entry of both lists is on exactly one row, a moved field has exactly two rows with the
     * same key, any other key is on one row, and the fields which keep their place are in order on both sides.
     */
    @Test
    void testEveryEntryIsOnExactlyOneRow() {
        Random random = new Random(42);
        List<String> fieldIds = List.of("a", "b", "c", "d", "e", "f");
        for (int run = 0; run < 500; run++) {
            List<String> left = randomList(random, fieldIds);
            List<String> right = randomList(random, fieldIds);

            List<LayoutFieldAlignment.Row> rows = align(String.join(",", left), String.join(",", right));

            assertCoversEveryEntry(left, rows.stream().filter(row -> row.left() != null).map(LayoutFieldAlignment.Row::leftPosition).toList());
            assertCoversEveryEntry(right, rows.stream().filter(row -> row.right() != null).map(LayoutFieldAlignment.Row::rightPosition).toList());
            Map<String, List<LayoutDiffStatus>> statusesByKey = new HashMap<>();
            rows.forEach(row -> statusesByKey.computeIfAbsent(row.key(), key -> new ArrayList<>()).add(row.status()));
            statusesByKey.values().forEach(statuses -> assertEquals(statuses.contains(MOVED) ? List.of(MOVED, MOVED) : List.of(statuses.get(0)), statuses));
            List<LayoutFieldAlignment.Row> kept = rows.stream().filter(row -> row.status() == SAME || row.status() == MODIFIED).toList();
            assertInOrder(kept.stream().map(LayoutFieldAlignment.Row::leftPosition).toList());
            assertInOrder(kept.stream().map(LayoutFieldAlignment.Row::rightPosition).toList());
            assertTrue(rows.stream().noneMatch(row -> row.status() == ADDED && row.right() != null || row.status() == REMOVED && row.left() != null));
        }
    }

    private static void assertCoversEveryEntry(List<String> entries, List<Integer> positions) {
        List<Integer> sorted = new ArrayList<>(positions);
        Collections.sort(sorted);
        List<Integer> expected = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            expected.add(i);
        }
        assertEquals(expected, sorted);
    }

    private static void assertInOrder(List<Integer> positions) {
        for (int i = 1; i < positions.size(); i++) {
            assertTrue(positions.get(i - 1) < positions.get(i));
        }
    }

    private static List<String> randomList(Random random, List<String> fieldIds) {
        List<String> list = new ArrayList<>();
        int size = random.nextInt(7);
        for (int i = 0; i < size; i++) {
            list.add(fieldIds.get(random.nextInt(fieldIds.size())));
        }
        return list;
    }

    private static List<LayoutFieldAlignment.Row> align(String left, String right) {
        return LayoutFieldAlignment.alignList(END, LayoutFieldToken.parseList(left), LayoutFieldToken.parseList(right));
    }

    private static Map<String, List<LayoutFieldToken>> lists(String... groupsAndFields) {
        Map<String, List<LayoutFieldToken>> lists = new LinkedHashMap<>();
        for (int i = 0; i + 1 < groupsAndFields.length; i += 2) {
            lists.put(groupsAndFields[i], LayoutFieldToken.parseList(groupsAndFields[i + 1]));
        }
        return lists;
    }

    private static List<String> describe(List<LayoutFieldAlignment.Row> rows) {
        return rows.stream()
                .map(row -> "%s %s|%s".formatted(row.status(), row.left() == null ? "" : row.left().fieldId(), row.right() == null ? "" : row.right().fieldId()))
                .toList();
    }
}
