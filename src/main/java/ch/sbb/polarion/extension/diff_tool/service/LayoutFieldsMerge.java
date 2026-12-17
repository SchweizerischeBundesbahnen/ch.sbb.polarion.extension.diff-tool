package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Applies the selected differences of the field lists of two layouts to the lists of the target layout.
 * <p>
 * The input is what {@link LayoutFieldAlignment} made of the two layouts, so the merge applies what the diff showed.
 * A difference is selected by its key; both rows of a moved field have the same key. The target lists are rebuilt:
 * <ol>
 *     <li>A selected removed field is taken out. So is a selected moved field, from where the target has it.</li>
 *     <li>A selected modified field gets the entry of the source, in its place.</li>
 *     <li>A selected added or moved field is put after the nearest field before it in the source list which is in its
 *     source place in the target list: one in both lists and not moved, or one this merge put there. Without such a
 *     field, it goes to the start. The fields are put in source order, so added fields keep their order.</li>
 * </ol>
 * A field which is not selected keeps its entry and its place. With every difference selected, the target lists
 * become equal to the source lists. Entries are moved as they are, so their render style and link role filter go along.
 */
final class LayoutFieldsMerge {

    /**
     * @param lists           the merged field lists of the target layout, by list
     * @param takenFromSource the entries the merge took from the source layout
     * @param unknownKeys     the selected keys which name no difference
     */
    record Result(@NotNull Map<String, List<LayoutFieldToken>> lists, @NotNull List<LayoutFieldToken> takenFromSource, @NotNull Set<String> unknownKeys) {
    }

    private LayoutFieldsMerge() {
    }

    static @NotNull Result merge(@NotNull Map<String, List<LayoutFieldAlignment.Row>> rows, @NotNull Set<String> selectedKeys) {
        Set<String> unknownKeys = new TreeSet<>(selectedKeys);
        rows.values().stream().flatMap(List::stream).filter(row -> row.status() != LayoutDiffStatus.SAME).map(LayoutFieldAlignment.Row::key).forEach(unknownKeys::remove);

        Map<String, List<LayoutFieldToken>> lists = new LinkedHashMap<>();
        rows.forEach((list, listRows) -> lists.put(list, targetList(listRows)));
        List<LayoutFieldToken> takenFromSource = new ArrayList<>();
        rows.forEach((list, listRows) -> listRows.stream()
                .filter(row -> selectedKeys.contains(row.key()))
                .forEach(row -> applyInPlace(lists.get(list), row, takenFromSource)));
        rows.forEach((list, listRows) -> insertSourceEntries(lists.get(list), listRows, selectedKeys, takenFromSource));
        return new Result(lists, takenFromSource, unknownKeys);
    }

    private static @NotNull List<LayoutFieldToken> targetList(@NotNull List<LayoutFieldAlignment.Row> rows) {
        return rows.stream()
                .filter(row -> row.right() != null)
                .sorted(Comparator.comparing(LayoutFieldAlignment.Row::rightPosition))
                .map(LayoutFieldAlignment.Row::right)
                .collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
    }

    /**
     * Takes out a removed field and a moved one from where the target has it, and replaces a modified entry.
     */
    private static void applyInPlace(@NotNull List<LayoutFieldToken> list, @NotNull LayoutFieldAlignment.Row row, @NotNull List<LayoutFieldToken> takenFromSource) {
        if (row.right() == null) {
            return;
        }
        int index = indexOf(list, row.right());
        if (row.status() == LayoutDiffStatus.REMOVED || row.status() == LayoutDiffStatus.MOVED) {
            list.remove(index);
        } else if (row.status() == LayoutDiffStatus.MODIFIED && row.left() != null) {
            list.set(index, row.left());
            takenFromSource.add(row.left());
        }
    }

    /**
     * Puts the selected added and moved fields of the source after their anchor, in source order. The rows of a list
     * have the entries of the source in source order.
     */
    private static void insertSourceEntries(@NotNull List<LayoutFieldToken> list, @NotNull List<LayoutFieldAlignment.Row> rows, @NotNull Set<String> selectedKeys,
                                            @NotNull List<LayoutFieldToken> takenFromSource) {
        LayoutFieldToken anchor = null;
        for (LayoutFieldAlignment.Row row : rows) {
            LayoutFieldToken source = row.left();
            if (source == null) {
                continue;
            }
            boolean selected = selectedKeys.contains(row.key());
            switch (row.status()) {
                case SAME -> anchor = row.right();
                case MODIFIED -> anchor = selected ? source : row.right();
                case LayoutDiffStatus status when selected && (status == LayoutDiffStatus.ADDED || status == LayoutDiffStatus.MOVED) -> {
                    list.add(anchor == null ? 0 : indexOf(list, anchor) + 1, source);
                    takenFromSource.add(source);
                    anchor = source;
                }
                default -> {
                    // An added or moved field which is not selected stays out, and a removed one has no entry in the source
                }
            }
        }
    }

    /**
     * Two entries of a list may be equal, so an entry is found by identity.
     */
    @SuppressWarnings("java:S1698") // identity on purpose
    private static int indexOf(@NotNull List<LayoutFieldToken> list, @Nullable LayoutFieldToken token) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == token) {
                return i;
            }
        }
        throw new IllegalStateException("Entry '%s' is not in the list".formatted(Objects.toString(token)));
    }
}
