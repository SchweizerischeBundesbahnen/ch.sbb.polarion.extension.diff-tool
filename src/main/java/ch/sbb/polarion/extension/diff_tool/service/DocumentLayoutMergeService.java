package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutMergeSelection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeDirection;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.ITrackerProject;
import com.polarion.alm.tracker.model.ITypeOpt;
import com.polarion.core.util.types.Text;
import com.polarion.platform.persistence.IEnumeration;
import com.polarion.platform.persistence.model.IStructure;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static ch.sbb.polarion.extension.diff_tool.report.MergeReport.OperationResultType.CREATED;
import static ch.sbb.polarion.extension.diff_tool.report.MergeReport.OperationResultType.DELETED;
import static ch.sbb.polarion.extension.diff_tool.report.MergeReport.OperationResultType.MODIFIED;
import static ch.sbb.polarion.extension.diff_tool.report.MergeReport.OperationResultType.WARNING;
import static ch.sbb.polarion.extension.diff_tool.service.DocumentLayoutDiffService.FIELDS_AT_END_AS_TABLE;
import static ch.sbb.polarion.extension.diff_tool.service.DocumentLayoutDiffService.HIDDEN;
import static ch.sbb.polarion.extension.diff_tool.service.DocumentLayoutDiffService.NO_PAGE_BREAK;

/**
 * Copies the work item configuration a document itself holds: the rendering layout of a work item type
 * (which fields it shows and how) and the list of types the document allows.
 * <p>
 * Only the document is modified, never the project configuration. {@link #copyMissingLayouts} leaves a layout which
 * already exists in the target document as it is, so a chapter merge never overwrites decisions taken there.
 * {@link #mergeLayouts} changes such a layout, but only in what the user selected in the Layout diff.
 */
public class DocumentLayoutMergeService {

    /**
     * @param copiedLayoutTypeIds IDs of the types whose layout was copied into the target document
     * @param allowedTypeIds      IDs of the types which were added to the target document's list of allowed types
     */
    public record LayoutSyncResult(@NotNull List<String> copiedLayoutTypeIds, @NotNull List<String> allowedTypeIds) {
    }

    /**
     * Copies into the target document the layouts of those work item types which the source document configures
     * and the target one does not, and allows these types in the target document.
     */
    public @NotNull LayoutSyncResult copyMissingLayouts(@NotNull IModule sourceModule, @NotNull IModule targetModule, @NotNull Set<String> workItemTypeIds) {
        List<String> copiedTypeIds = new ArrayList<>();
        for (String typeId : workItemTypeIds) {
            IModule.IRenderingLayoutStruct sourceLayout = findLayout(sourceModule, typeId);
            if (sourceLayout != null && isUsable(sourceLayout) && findLayout(targetModule, typeId) == null) {
                copyLayout(sourceLayout, targetModule);
                copiedTypeIds.add(typeId);
            }
        }
        return new LayoutSyncResult(copiedTypeIds, allowWorkItemTypes(targetModule, workItemTypeIds));
    }

    @VisibleForTesting
    @Nullable
    IModule.IRenderingLayoutStruct findLayout(@NotNull IModule module, @NotNull String typeId) {
        List<IModule.IRenderingLayoutStruct> layouts = module.getRenderingLayouts();
        return layouts == null ? null : layouts.stream().filter(layout -> typeId.equals(layout.getType())).findFirst().orElse(null);
    }

    /**
     * A layout without a layouter is one the target document could not render, and a document Polarion cannot
     * render is a document it refuses to open. Such a layout is left where it is rather than copied.
     */
    @VisibleForTesting
    boolean isUsable(@NotNull IModule.IRenderingLayoutStruct layout) {
        return !isBlank(layout.getType()) && !isBlank(layout.getLayouter());
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.isBlank();
    }

    @VisibleForTesting
    void copyLayout(@NotNull IModule.IRenderingLayoutStruct sourceLayout, @NotNull IModule targetModule) {
        IModule.IRenderingLayoutStruct targetLayout = targetModule.addRenderingLayout(sourceLayout.getLabel(), sourceLayout.getType(), sourceLayout.getLayouter());
        for (IStructure property : properties(sourceLayout)) {
            Object key = property.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES_KEY);
            Object value = property.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES_VALUE);
            if (key != null) {
                targetLayout.setProperty(String.valueOf(key), value == null ? null : String.valueOf(value));
            }
        }
    }

    /**
     * Properties of a layout are a collection of key/value structures, so they can be copied as a whole
     * without knowing which properties the layouter of a certain type supports.
     */
    @SuppressWarnings("unchecked")
    static @NotNull Collection<IStructure> properties(@NotNull IModule.IRenderingLayoutStruct layout) {
        Object properties = layout.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES);
        return properties instanceof Collection<?> collection ? (Collection<IStructure>) collection : List.of();
    }

    /**
     * Extends the document's list of allowed work item types. An empty list means that all types are allowed,
     * so in that case nothing has to be done.
     * <p>
     * The types are added to the list the document already holds. {@code allowedWITypes} is a list field
     * ({@code Module.getAllowedWITypes} is {@code getValue("allowedWITypes")}), and a list field is never written
     * as a whole - which is also how {@code IModule.addRenderingLayout} puts a layout into its own list.
     *
     * @return IDs of the types which were added
     */
    @VisibleForTesting
    @NotNull
    List<String> allowWorkItemTypes(@NotNull IModule targetModule, @NotNull Set<String> workItemTypeIds) {
        List<ITypeOpt> allowedTypes = targetModule.getAllowedWITypes();
        if (allowedTypes == null || allowedTypes.isEmpty()) {
            return List.of();
        }
        List<String> allowedTypeIds = allowedTypes.stream().map(ITypeOpt::getId).toList();
        List<ITypeOpt> typesToAdd = workItemTypeIds.stream()
                .filter(typeId -> !allowedTypeIds.contains(typeId))
                .map(typeId -> targetModule.getProject().getWorkItemTypeEnum().wrapOption(typeId))
                .filter(Objects::nonNull)
                .toList();
        typesToAdd.forEach(allowedTypes::add);
        return typesToAdd.stream().map(ITypeOpt::getId).toList();
    }

    /**
     * Merges the selected differences of the layouts of the source document into the target document.
     * <p>
     * Field differences are named by the keys of the diff. The caller makes sure that neither document changed since
     * that diff. Nothing is saved here.
     */
    public void mergeLayouts(@NotNull IModule sourceModule, @NotNull IModule targetModule, @NotNull List<LayoutMergeSelection> selections,
                             @NotNull DocumentsLayoutMergeContext context) {
        for (LayoutMergeSelection selection : selections) {
            String typeId = selection.getTypeId();
            if (isBlank(typeId)) {
                continue;
            }
            IModule.IRenderingLayoutStruct sourceLayout = findLayout(sourceModule, typeId);
            IModule.IRenderingLayoutStruct targetLayout = findLayout(targetModule, typeId);
            if (sourceLayout == null && targetLayout == null) {
                context.reportEntry(WARNING, typeId, "neither document has a layout for this type");
            } else if (targetLayout == null) {
                createLayout(sourceLayout, targetModule, context);
            } else if (sourceLayout == null) {
                deleteLayout(targetLayout, targetModule, context);
            } else {
                mergeLayout(sourceLayout, targetLayout, targetModule, selection, context);
            }
        }
    }

    private void createLayout(@NotNull IModule.IRenderingLayoutStruct sourceLayout, @NotNull IModule targetModule, @NotNull DocumentsLayoutMergeContext context) {
        String typeId = sourceLayout.getType();
        if (!isUsable(sourceLayout)) {
            context.reportEntry(WARNING, typeId, "layout has no layouter, it is not copied");
            return;
        }
        copyLayout(sourceLayout, targetModule);
        context.reportEntry(CREATED, typeId, "layout created");
        allowWorkItemTypes(targetModule, Set.of(typeId)).forEach(allowed -> context.reportEntry(MODIFIED, allowed, "type allowed in the document"));
        warnAboutUnknownLinkRoles(DocumentLayoutDiffService.propertyValues(sourceLayout).values().stream()
                .flatMap(fields -> LayoutFieldToken.parseList(fields).stream()).toList(), targetModule, typeId, context);
    }

    /**
     * The type stays allowed in the document: only the way its work items are shown goes back to the default.
     * <p>
     * Work items name their layout by its position in the list (see {@link WorkItemLayoutReferences}). A layout which
     * a work item uses is kept, as the Work Item Presentation dialog of Polarion keeps it. The references to the
     * layouts after a deleted one are moved up, so that they still name the same layout.
     */
    private void deleteLayout(@NotNull IModule.IRenderingLayoutStruct targetLayout, @NotNull IModule targetModule, @NotNull DocumentsLayoutMergeContext context) {
        List<IModule.IRenderingLayoutStruct> layouts = targetModule.getRenderingLayouts();
        int position = layouts.indexOf(targetLayout);
        Text page = targetModule.getHomePageContent();
        String pageContent = page == null || page.getContent() == null ? "" : page.getContent();
        if (WorkItemLayoutReferences.usedLayouts(pageContent).contains(position)) {
            context.reportEntry(WARNING, targetLayout.getType(), "layout is used by work items of the document, it is not deleted");
        } else if (position >= 0 && layouts.remove(targetLayout)) {
            String shiftedContent = WorkItemLayoutReferences.afterLayoutRemoved(pageContent, position);
            if (!shiftedContent.equals(pageContent)) {
                writePage(targetModule, shiftedContent);
            }
            context.reportEntry(DELETED, targetLayout.getType(), "layout deleted");
        } else {
            context.reportEntry(WARNING, targetLayout.getType(), "layout could not be deleted");
        }
    }

    /**
     * Writes the page as the document editor of Polarion does ({@code ProxyDocument.setHomePageContentHtml}).
     * {@code IModule.setHomePageContent} would put a line break after every part of the page, so the whole page would
     * change where only a layout parameter did. The editor also rebuilds the document tree from the page, which is not
     * needed here: no work item changes its place.
     */
    private static void writePage(@NotNull IModule module, @NotNull String content) {
        module.setValue(IModule.KEY_HOMEPAGECONTENT, Text.html(content));
    }

    private void mergeLayout(@NotNull IModule.IRenderingLayoutStruct sourceLayout, @NotNull IModule.IRenderingLayoutStruct targetLayout, @NotNull IModule targetModule,
                             @NotNull LayoutMergeSelection selection, @NotNull DocumentsLayoutMergeContext context) {
        String typeId = targetLayout.getType();
        Map<String, String> sourceProperties = DocumentLayoutDiffService.propertyValues(sourceLayout);
        Map<String, String> targetProperties = DocumentLayoutDiffService.propertyValues(targetLayout);

        if (selection.isLabel()) {
            String label = Objects.toString(sourceLayout.getLabel(), "");
            if (!label.equals(Objects.toString(targetLayout.getLabel(), ""))) {
                targetLayout.setLabel(label);
                context.reportEntry(MODIFIED, typeId, "label set to '%s'".formatted(label));
            }
        }
        if (selection.isLayouter()) {
            if (isBlank(sourceLayout.getLayouter())) {
                context.reportEntry(WARNING, typeId, "source layout has no layouter, the target one is kept");
            } else if (!sourceLayout.getLayouter().equals(targetLayout.getLayouter())) {
                targetLayout.setLayouter(sourceLayout.getLayouter());
                context.reportEntry(MODIFIED, typeId, "layouter set to '%s'".formatted(sourceLayout.getLayouter()));
            }
        }
        mergeFlag(FIELDS_AT_END_AS_TABLE, selection.isFieldsAtEndAsTable(), sourceProperties, targetProperties, targetLayout, context);
        mergeFlag(HIDDEN, selection.isHidden(), sourceProperties, targetProperties, targetLayout, context);
        mergeFlag(NO_PAGE_BREAK, selection.isNoPageBreak(), sourceProperties, targetProperties, targetLayout, context);
        mergeFields(selection.getFields(), sourceProperties, targetProperties, targetLayout, targetModule, context);
    }

    /**
     * Sets an on/off property of the target layout to the value of the source layout, if it is selected and differs.
     */
    private void mergeFlag(@NotNull String key, boolean selected, @NotNull Map<String, String> sourceProperties, @NotNull Map<String, String> targetProperties,
                           @NotNull IModule.IRenderingLayoutStruct targetLayout, @NotNull DocumentsLayoutMergeContext context) {
        String value = DocumentLayoutDiffService.flag(sourceProperties, key);
        if (selected && !value.equals(DocumentLayoutDiffService.flag(targetProperties, key))) {
            targetLayout.setProperty(key, value);
            context.reportEntry(MODIFIED, targetLayout.getType(), "'%s' set to '%s'".formatted(key, value));
        }
    }

    /**
     * Applies the selected field differences to the field lists of the target layout, as {@link LayoutFieldsMerge}
     * describes. Only a list which changes is written.
     */
    private void mergeFields(@Nullable List<String> selectedKeys, @NotNull Map<String, String> sourceProperties, @NotNull Map<String, String> targetProperties,
                             @NotNull IModule.IRenderingLayoutStruct targetLayout, @NotNull IModule targetModule, @NotNull DocumentsLayoutMergeContext context) {
        if (selectedKeys == null || selectedKeys.isEmpty()) {
            return;
        }
        String typeId = targetLayout.getType();
        // The keys are those of the diff, which aligns the left document against the right one, whichever way the merge goes
        Map<String, List<LayoutFieldAlignment.Row>> rows = context.getDirection() == MergeDirection.LEFT_TO_RIGHT
                ? DocumentLayoutDiffService.fieldLists(sourceProperties, targetProperties)
                : LayoutFieldAlignment.mirror(DocumentLayoutDiffService.fieldLists(targetProperties, sourceProperties));
        LayoutFieldsMerge.Result result = LayoutFieldsMerge.merge(rows, new HashSet<>(selectedKeys));
        result.unknownKeys().forEach(key -> context.reportEntry(WARNING, typeId, "'%s' is no difference of the layouts".formatted(key)));
        result.lists().forEach((list, tokens) -> {
            String mergedFields = join(tokens);
            if (!mergedFields.equals(join(LayoutFieldToken.parseList(targetProperties.get(list))))) {
                targetLayout.setProperty(list, mergedFields);
                context.reportEntry(MODIFIED, typeId, "'%s' set to '%s'".formatted(list, mergedFields));
            }
        });
        warnAboutUnknownLinkRoles(result.takenFromSource(), targetModule, typeId, context);
    }

    private static @NotNull String join(@NotNull List<LayoutFieldToken> tokens) {
        return String.join(LayoutFieldToken.FIELDS_SEPARATOR, tokens.stream().map(LayoutFieldToken::token).toList());
    }

    /**
     * A link role filter names roles of the source project. A role the target project does not know is kept, since
     * the target project may get it later, but the merge report says so.
     */
    @VisibleForTesting
    void warnAboutUnknownLinkRoles(@NotNull List<LayoutFieldToken> tokens, @NotNull IModule targetModule, @NotNull String typeId,
                                   @NotNull DocumentsLayoutMergeContext context) {
        ITrackerProject project = targetModule.getProject();
        IEnumeration<ILinkRoleOpt> linkRoles = project == null ? null : project.getWorkItemLinkRoleEnum();
        if (linkRoles == null) {
            return;
        }
        tokens.stream()
                .filter(token -> token.linkRoles() != null)
                .flatMap(token -> token.linkRoles().stream())
                .distinct()
                .filter(roleId -> {
                    ILinkRoleOpt role = linkRoles.wrapOption(roleId);
                    return role == null || role.isPhantom();
                })
                .forEach(roleId -> context.reportEntry(WARNING, typeId, "link role '%s' does not exist in the target project".formatted(roleId)));
    }
}
