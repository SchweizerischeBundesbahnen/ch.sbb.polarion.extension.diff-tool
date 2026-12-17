package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutField;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutFieldPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutValuePair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutsPair;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.ITrackerProject;
import com.polarion.alm.tracker.model.ITypeOpt;
import com.polarion.alm.tracker.model.IWorkItem;
import com.polarion.platform.persistence.model.IStructure;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Compares the work item layouts of two documents (Document > Work Item Presentation).
 * <p>
 * Layouts are paired by work item type. Inside a pair, the entries of the field lists are matched by field, as
 * {@link LayoutFieldAlignment} describes. The left document is the source and the right one the target.
 */
public class DocumentLayoutDiffService {

    public static final String FIELDS_AT_START = "fieldsAtStart";
    public static final String FIELDS_AT_END = "fieldsAtEnd";
    public static final String SIDEBAR_WORK_ITEM_FIELDS = "sidebarWorkItemFields";
    public static final String FIELDS_AT_END_AS_TABLE = "fieldsAtEndAsTable";
    public static final String HIDDEN = "hidden";
    public static final String NO_PAGE_BREAK = "noPageBreak";
    /**
     * The field lists, in the order of the view.
     */
    static final List<String> FIELD_LISTS = List.of(FIELDS_AT_START, FIELDS_AT_END, SIDEBAR_WORK_ITEM_FIELDS);
    /**
     * The lists a field can move between: the sidebar does not exclude the others, it is a list of its own.
     */
    static final Set<String> LINKED_FIELD_LISTS = Set.of(FIELDS_AT_START, FIELDS_AT_END);

    private final PolarionService polarionService;

    public DocumentLayoutDiffService(@NotNull PolarionService polarionService) {
        this.polarionService = polarionService;
    }

    /**
     * @return the pairs in the order of both documents: see {@link #typeOrder}
     */
    public @NotNull List<LayoutsPair> diffLayouts(@NotNull IModule leftModule, @NotNull IModule rightModule) {
        Map<String, IModule.IRenderingLayoutStruct> leftLayouts = layoutsByType(leftModule);
        Map<String, IModule.IRenderingLayoutStruct> rightLayouts = layoutsByType(rightModule);

        return typeOrder(List.copyOf(leftLayouts.keySet()), List.copyOf(rightLayouts.keySet())).stream()
                .map(typeId -> diffLayout(typeId, leftModule, leftLayouts.get(typeId), rightModule, rightLayouts.get(typeId)))
                .toList();
    }

    /**
     * The types of both documents in one order. The left order is kept. A type only the right document has goes after
     * the nearest type before it there which both documents have, as an added field does in a merge. In such a gap, the
     * types of the left document only come first, as for field rows.
     */
    @VisibleForTesting
    static @NotNull List<String> typeOrder(@NotNull List<String> leftTypeIds, @NotNull List<String> rightTypeIds) {
        Set<String> leftTypes = new HashSet<>(leftTypeIds);
        // The right-only types after each common type, and those before any of them under null
        Map<String, List<String>> rightOnlyAfter = new HashMap<>();
        String anchor = null;
        for (String typeId : rightTypeIds) {
            if (leftTypes.contains(typeId)) {
                anchor = typeId;
            } else {
                rightOnlyAfter.computeIfAbsent(anchor, key -> new ArrayList<>()).add(typeId);
            }
        }

        List<String> order = new ArrayList<>();
        List<String> pending = rightOnlyAfter.getOrDefault(null, List.of());
        for (String typeId : leftTypeIds) {
            if (rightTypeIds.contains(typeId)) {
                order.addAll(pending);
                pending = rightOnlyAfter.getOrDefault(typeId, List.of());
            }
            order.add(typeId);
        }
        order.addAll(pending);
        return order;
    }

    /**
     * A layout without a type applies to no work item, and Polarion uses the first layout of a type, so a later one is ignored too.
     */
    @VisibleForTesting
    @NotNull
    Map<String, IModule.IRenderingLayoutStruct> layoutsByType(@NotNull IModule module) {
        Map<String, IModule.IRenderingLayoutStruct> layouts = new LinkedHashMap<>();
        List<IModule.IRenderingLayoutStruct> renderingLayouts = module.getRenderingLayouts();
        if (renderingLayouts != null) {
            for (IModule.IRenderingLayoutStruct layout : renderingLayouts) {
                String typeId = layout.getType();
                if (typeId != null && !typeId.isBlank()) {
                    layouts.putIfAbsent(typeId, layout);
                }
            }
        }
        return layouts;
    }

    @VisibleForTesting
    @NotNull
    LayoutsPair diffLayout(@NotNull String typeId, @NotNull IModule leftModule, @Nullable IModule.IRenderingLayoutStruct leftLayout,
                           @NotNull IModule rightModule, @Nullable IModule.IRenderingLayoutStruct rightLayout) {
        Map<String, String> leftProperties = leftLayout == null ? Map.of() : propertyValues(leftLayout);
        Map<String, String> rightProperties = rightLayout == null ? Map.of() : propertyValues(rightLayout);
        Map<String, String> leftNames = leftLayout == null ? Map.of() : fieldNames(leftModule, typeId);
        Map<String, String> rightNames = rightLayout == null ? Map.of() : fieldNames(rightModule, typeId);
        Map<String, List<LayoutFieldPair>> fields = diffFields(leftProperties, leftNames, rightProperties, rightNames);

        return LayoutsPair.builder()
                .typeId(typeId)
                .typeName(typeName(typeId, leftLayout != null ? leftModule : rightModule))
                .leftPresent(leftLayout != null)
                .rightPresent(rightLayout != null)
                .label(valuePair(leftLayout == null ? null : Objects.toString(leftLayout.getLabel(), ""),
                        rightLayout == null ? null : Objects.toString(rightLayout.getLabel(), "")))
                .layouter(valuePair(leftLayout == null ? null : Objects.toString(leftLayout.getLayouter(), ""),
                        rightLayout == null ? null : Objects.toString(rightLayout.getLayouter(), "")))
                .fieldsAtEndAsTable(flagPair(FIELDS_AT_END_AS_TABLE, leftLayout == null ? null : leftProperties, rightLayout == null ? null : rightProperties))
                .hidden(flagPair(HIDDEN, leftLayout == null ? null : leftProperties, rightLayout == null ? null : rightProperties))
                .noPageBreak(flagPair(NO_PAGE_BREAK, leftLayout == null ? null : leftProperties, rightLayout == null ? null : rightProperties))
                .fieldsAtStart(fields.get(FIELDS_AT_START))
                .fieldsAtEnd(fields.get(FIELDS_AT_END))
                .sidebarFields(fields.get(SIDEBAR_WORK_ITEM_FIELDS))
                .build();
    }

    /**
     * @return the rows of each field list, by list
     */
    private static @NotNull Map<String, List<LayoutFieldPair>> diffFields(@NotNull Map<String, String> leftProperties, @NotNull Map<String, String> leftNames,
                                                                          @NotNull Map<String, String> rightProperties, @NotNull Map<String, String> rightNames) {
        Map<String, List<LayoutFieldPair>> fields = new HashMap<>();
        fieldLists(leftProperties, rightProperties).forEach((list, rows) -> fields.put(list, rows.stream()
                .map(row -> LayoutFieldPair.builder()
                        .key(row.key())
                        .leftPosition(row.leftPosition())
                        .rightPosition(row.rightPosition())
                        .leftField(toField(row.left(), leftNames))
                        .rightField(toField(row.right(), rightNames))
                        .status(row.status())
                        .movedGroup(row.movedGroup())
                        .modified(row.modified())
                        .build())
                .toList()));
        return fields;
    }

    /**
     * Aligns the field lists of two layouts. The merge uses it too, so it applies the differences the diff showed.
     */
    static @NotNull Map<String, List<LayoutFieldAlignment.Row>> fieldLists(@NotNull Map<String, String> leftProperties, @NotNull Map<String, String> rightProperties) {
        Map<String, List<LayoutFieldToken>> left = new LinkedHashMap<>();
        Map<String, List<LayoutFieldToken>> right = new LinkedHashMap<>();
        for (String list : FIELD_LISTS) {
            left.put(list, LayoutFieldToken.parseList(leftProperties.get(list)));
            right.put(list, LayoutFieldToken.parseList(rightProperties.get(list)));
        }
        return LayoutFieldAlignment.align(left, right, LINKED_FIELD_LISTS);
    }

    private static @NotNull LayoutValuePair valuePair(@Nullable String left, @Nullable String right) {
        return LayoutValuePair.builder().left(left).right(right).status(LayoutDiffStatus.of(left, right, Objects.equals(left, right))).build();
    }

    /**
     * An on/off property of a layout: 'fieldsAtEndAsTable', 'hidden' or 'noPageBreak'. Polarion often stores the key
     * without a value: only 'true' turns the option on.
     *
     * @return 'true' or 'false'
     */
    static @NotNull String flag(@NotNull Map<String, String> properties, @NotNull String key) {
        return Boolean.toString(Boolean.parseBoolean(Objects.toString(properties.get(key), "").trim()));
    }

    private static @NotNull LayoutValuePair flagPair(@NotNull String key, @Nullable Map<String, String> leftProperties, @Nullable Map<String, String> rightProperties) {
        return valuePair(leftProperties == null ? null : flag(leftProperties, key), rightProperties == null ? null : flag(rightProperties, key));
    }

    private static @Nullable LayoutField toField(@Nullable LayoutFieldToken token, @NotNull Map<String, String> names) {
        if (token == null) {
            return null;
        }
        return LayoutField.builder()
                .token(token.token())
                .fieldId(token.fieldId())
                .name(names.get(token.fieldId()))
                .renderType(token.renderType())
                .linkRoles(token.linkRoles())
                .noStructure(token.noStructure())
                .build();
    }

    /**
     * @return the properties of a layout by key; a key the layout holds more than once has its last value
     */
    static @NotNull Map<String, String> propertyValues(@NotNull IModule.IRenderingLayoutStruct layout) {
        Map<String, String> values = new HashMap<>();
        for (IStructure property : DocumentLayoutMergeService.properties(layout)) {
            Object key = property.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES_KEY);
            Object value = property.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES_VALUE);
            if (key != null) {
                values.put(String.valueOf(key), value == null ? null : String.valueOf(value));
            }
        }
        return values;
    }

    /**
     * Names of the fields a work item of this type has in the project of the document. A layout may list a field which
     * the project does not define (any more): it has no name then.
     * <p>
     * The names of the system fields come from {@link PolarionService#getStandardFields()}: the generic field metadata
     * uses the field ID as the label of a system field, since a prototype cannot give labels.
     */
    private @NotNull Map<String, String> fieldNames(@NotNull IModule module, @NotNull String typeId) {
        Map<String, String> names = new HashMap<>();
        ITrackerProject project = module.getProject();
        if (project == null) {
            return names;
        }
        polarionService.getStandardFields().stream()
                .filter(field -> field.getKey() != null && field.getName() != null)
                .forEach(field -> names.putIfAbsent(field.getKey(), field.getName()));
        polarionService.getCustomFields(IWorkItem.PROTO, project.getContextId(), typeId).stream()
                .filter(field -> field.getId() != null && field.getLabel() != null)
                .forEach(field -> names.putIfAbsent(field.getId(), field.getLabel()));
        return names;
    }

    private @NotNull String typeName(@NotNull String typeId, @NotNull IModule module) {
        ITrackerProject project = module.getProject();
        ITypeOpt type = project == null || project.getWorkItemTypeEnum() == null ? null : project.getWorkItemTypeEnum().wrapOption(typeId);
        String name = type == null || type.isPhantom() ? null : type.getName();
        return name == null || name.isBlank() ? typeId : name;
    }
}
