package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Matches the field lists of two work item layouts, the source (left) and the target (right) one.
 * <p>
 * Fields are matched by ID. A field which a list holds more than once is matched by occurrence: the first with the
 * first, the second with the second. The matched fields which keep their order make up the longest common subsequence
 * of the two lists. Any other matched field is moved. A field one list holds only is added (source) or removed (target).
 * <p>
 * A moved field gives two rows: one where the source has it, one where the target has it. Both rows have the same key,
 * since they are one difference. A field can also move between two linked lists, e.g. from the fields at the start to
 * the fields at the end. The diff and the merge both use this class, so the merge applies what the diff showed.
 */
final class LayoutFieldAlignment {

    private static final String KEY_SEPARATOR = "/";
    private static final String OCCURRENCE_SEPARATOR = "#";

    /**
     * One row of an aligned field list.
     *
     * @param key           identifies the difference within the layout; both rows of a moved field have the same key
     * @param leftPosition  where the source has the field, starting at 0; in {@code movedGroup} if it is set and this row
     *                      is where the target has the field
     * @param left          the entry of the source on this row
     * @param rightPosition where the target has the field, starting at 0; in {@code movedGroup} if it is set and this
     *                      row is where the source has the field
     * @param right         the entry of the target on this row
     * @param movedGroup    for a field moved between lists: the list the other row of the move is in
     * @param modified      whether the entries of the source and the target render differently
     */
    record Row(@NotNull String key, @NotNull LayoutDiffStatus status,
               @Nullable Integer leftPosition, @Nullable LayoutFieldToken left,
               @Nullable Integer rightPosition, @Nullable LayoutFieldToken right,
               @Nullable String movedGroup, boolean modified) {

        /**
         * The same row with the documents swapped: what one document has only, the other one has only. The key stays.
         */
        @NotNull Row mirrored() {
            LayoutDiffStatus mirroredStatus = switch (status) {
                case ADDED -> LayoutDiffStatus.REMOVED;
                case REMOVED -> LayoutDiffStatus.ADDED;
                default -> status;
            };
            return new Row(key, mirroredStatus, rightPosition, right, leftPosition, left, movedGroup, modified);
        }
    }

    private LayoutFieldAlignment() {
    }

    /**
     * The rows of {@link #align} with the documents swapped. A merge into the left document uses it: it applies the
     * differences of the diff the user saw, which aligned the left document against the right one. Aligning them the
     * other way round would give other keys, e.g. of two swapped fields the other one would be moved.
     */
    static @NotNull Map<String, List<Row>> mirror(@NotNull Map<String, List<Row>> rows) {
        Map<String, List<Row>> mirrored = new LinkedHashMap<>();
        rows.forEach((group, groupRows) -> mirrored.put(group, groupRows.stream().map(Row::mirrored).toList()));
        return mirrored;
    }

    /**
     * @param left         the field lists of the source layout, by list
     * @param right        the field lists of the target layout, by list
     * @param linkedGroups the lists a field can move between
     * @return the rows of each list, in the order of {@code left}, then the lists only {@code right} has
     */
    static @NotNull Map<String, List<Row>> align(@NotNull Map<String, List<LayoutFieldToken>> left, @NotNull Map<String, List<LayoutFieldToken>> right,
                                                 @NotNull Set<String> linkedGroups) {
        Map<String, List<Row>> rows = new LinkedHashMap<>();
        left.keySet().forEach(group -> rows.put(group, alignList(group, left.get(group), right.getOrDefault(group, List.of()))));
        right.keySet().stream()
                .filter(group -> !rows.containsKey(group))
                .forEach(group -> rows.put(group, alignList(group, List.of(), right.get(group))));
        linkMovesBetweenGroups(rows, linkedGroups);
        return rows;
    }

    static @NotNull List<Row> alignList(@NotNull String group, @NotNull List<LayoutFieldToken> left, @NotNull List<LayoutFieldToken> right) {
        int[] leftToRight = matchByOccurrence(left, right);
        int[] rightToLeft = new int[right.size()];
        Arrays.fill(rightToLeft, -1);
        for (int i = 0; i < leftToRight.length; i++) {
            if (leftToRight[i] >= 0) {
                rightToLeft[leftToRight[i]] = i;
            }
        }
        boolean[] kept = keptInOrder(leftToRight);

        List<Row> rows = new ArrayList<>();
        List<Integer> pendingLeft = new ArrayList<>();
        int nextRight = 0;
        for (int i = 0; i < left.size(); i++) {
            if (!kept[i]) {
                pendingLeft.add(i);
                continue;
            }
            pendingLeft.forEach(index -> rows.add(leftOnlyRow(group, left, right, leftToRight, index)));
            pendingLeft.clear();
            for (; nextRight < leftToRight[i]; nextRight++) {
                rows.add(rightOnlyRow(group, left, right, rightToLeft, nextRight));
            }
            LayoutFieldToken source = left.get(i);
            LayoutFieldToken target = right.get(leftToRight[i]);
            boolean modified = !source.rendersSameAs(target);
            rows.add(new Row(key(group, left, i), modified ? LayoutDiffStatus.MODIFIED : LayoutDiffStatus.SAME, i, source, leftToRight[i], target, null, modified));
            nextRight = leftToRight[i] + 1;
        }
        pendingLeft.forEach(index -> rows.add(leftOnlyRow(group, left, right, leftToRight, index)));
        for (; nextRight < right.size(); nextRight++) {
            rows.add(rightOnlyRow(group, left, right, rightToLeft, nextRight));
        }
        return rows;
    }

    /**
     * @return for each entry of {@code left}, the index of its counterpart in {@code right}, or -1
     */
    private static int[] matchByOccurrence(@NotNull List<LayoutFieldToken> left, @NotNull List<LayoutFieldToken> right) {
        Map<String, Integer> rightIndexes = new HashMap<>();
        for (int j = 0; j < right.size(); j++) {
            rightIndexes.put(occurrenceKey(right, j), j);
        }
        int[] leftToRight = new int[left.size()];
        for (int i = 0; i < left.size(); i++) {
            leftToRight[i] = rightIndexes.getOrDefault(occurrenceKey(left, i), -1);
        }
        return leftToRight;
    }

    /**
     * The matched entries which keep their order: the longest increasing subsequence of their target positions.
     * Of equally long ones, it takes the entries which come first in the source, so of two swapped fields the later
     * one is moved.
     */
    private static boolean[] keptInOrder(int[] leftToRight) {
        int size = leftToRight.length;
        int[] longestFrom = longestIncreasingFrom(leftToRight);
        int remaining = Arrays.stream(longestFrom).max().orElse(0);
        boolean[] kept = new boolean[size];
        int lastTarget = -1;
        for (int i = 0; i < size && remaining > 0; i++) {
            if (leftToRight[i] > lastTarget && longestFrom[i] == remaining) {
                kept[i] = true;
                lastTarget = leftToRight[i];
                remaining--;
            }
        }
        return kept;
    }

    /**
     * @return for each matched entry, the length of the longest increasing subsequence of target positions starting
     * with it; 0 for an entry without a counterpart
     */
    private static int[] longestIncreasingFrom(int[] leftToRight) {
        int[] longestFrom = new int[leftToRight.length];
        for (int i = leftToRight.length - 1; i >= 0; i--) {
            if (leftToRight[i] < 0) {
                continue;
            }
            longestFrom[i] = 1;
            for (int k = i + 1; k < leftToRight.length; k++) {
                if (leftToRight[k] > leftToRight[i]) {
                    longestFrom[i] = Math.max(longestFrom[i], longestFrom[k] + 1);
                }
            }
        }
        return longestFrom;
    }

    private static @NotNull Row leftOnlyRow(@NotNull String group, @NotNull List<LayoutFieldToken> left, @NotNull List<LayoutFieldToken> right,
                                            int[] leftToRight, int index) {
        LayoutFieldToken source = left.get(index);
        int counterpart = leftToRight[index];
        if (counterpart < 0) {
            return new Row(key(group, left, index), LayoutDiffStatus.ADDED, index, source, null, null, null, false);
        }
        return new Row(key(group, left, index), LayoutDiffStatus.MOVED, index, source, counterpart, null, null, !source.rendersSameAs(right.get(counterpart)));
    }

    private static @NotNull Row rightOnlyRow(@NotNull String group, @NotNull List<LayoutFieldToken> left, @NotNull List<LayoutFieldToken> right,
                                             int[] rightToLeft, int index) {
        LayoutFieldToken target = right.get(index);
        int counterpart = rightToLeft[index];
        if (counterpart < 0) {
            return new Row(key(group, right, index), LayoutDiffStatus.REMOVED, null, null, index, target, null, false);
        }
        return new Row(key(group, left, counterpart), LayoutDiffStatus.MOVED, counterpart, null, index, target, null, !left.get(counterpart).rendersSameAs(target));
    }

    /**
     * A field the source has in one linked list only, and the target in another one only, moved between them.
     */
    private static void linkMovesBetweenGroups(@NotNull Map<String, List<Row>> rows, @NotNull Set<String> linkedGroups) {
        for (Map.Entry<String, List<Row>> sourceGroup : rows.entrySet()) {
            if (!linkedGroups.contains(sourceGroup.getKey())) {
                continue;
            }
            List<Row> sourceRows = sourceGroup.getValue();
            for (int i = 0; i < sourceRows.size(); i++) {
                Row added = sourceRows.get(i);
                if (added.status() == LayoutDiffStatus.ADDED) {
                    linkToRemovedRow(rows, linkedGroups, sourceGroup.getKey(), sourceRows, i, added);
                }
            }
        }
    }

    private static void linkToRemovedRow(@NotNull Map<String, List<Row>> rows, @NotNull Set<String> linkedGroups, @NotNull String sourceGroup,
                                         @NotNull List<Row> sourceRows, int addedIndex, @NotNull Row added) {
        for (Map.Entry<String, List<Row>> targetGroup : rows.entrySet()) {
            if (targetGroup.getKey().equals(sourceGroup) || !linkedGroups.contains(targetGroup.getKey())) {
                continue;
            }
            List<Row> targetRows = targetGroup.getValue();
            for (int j = 0; j < targetRows.size(); j++) {
                Row removed = targetRows.get(j);
                if (removed.status() == LayoutDiffStatus.REMOVED && removed.right() != null && added.left() != null
                        && removed.right().fieldId().equals(added.left().fieldId())) {
                    boolean modified = !added.left().rendersSameAs(removed.right());
                    sourceRows.set(addedIndex, new Row(added.key(), LayoutDiffStatus.MOVED, added.leftPosition(), added.left(),
                            removed.rightPosition(), null, targetGroup.getKey(), modified));
                    targetRows.set(j, new Row(added.key(), LayoutDiffStatus.MOVED, added.leftPosition(), null,
                            removed.rightPosition(), removed.right(), sourceGroup, modified));
                    return;
                }
            }
        }
    }

    /**
     * The key of the entry at {@code index}: its list and field ID, with the occurrence if it is not the first one,
     * e.g. 'fieldsAtEnd/status' or 'fieldsAtEnd/status#2'.
     */
    static @NotNull String key(@NotNull String group, @NotNull List<LayoutFieldToken> tokens, int index) {
        return group + KEY_SEPARATOR + occurrenceKey(tokens, index);
    }

    private static @NotNull String occurrenceKey(@NotNull List<LayoutFieldToken> tokens, int index) {
        String fieldId = tokens.get(index).fieldId();
        int occurrence = 1;
        for (int i = 0; i < index; i++) {
            if (tokens.get(i).fieldId().equals(fieldId)) {
                occurrence++;
            }
        }
        return occurrence == 1 ? fieldId : fieldId + OCCURRENCE_SEPARATOR + occurrence;
    }
}
