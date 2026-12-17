package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.report.MergeReport;
import ch.sbb.polarion.extension.diff_tool.report.MergeReportEntry;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutMergeSelection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeDirection;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.ITrackerProject;
import com.polarion.alm.tracker.model.ITypeOpt;
import com.polarion.core.util.types.Text;
import com.polarion.platform.persistence.IEnumeration;
import com.polarion.platform.persistence.model.IStructure;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DocumentLayoutMergeServiceTest {

    private DocumentLayoutMergeService service;
    private IModule sourceModule;
    private IModule targetModule;

    @BeforeEach
    void init() {
        service = new DocumentLayoutMergeService();
        sourceModule = mock(IModule.class);
        targetModule = mock(IModule.class);
        when(sourceModule.getRenderingLayouts()).thenReturn(new ArrayList<>());
        when(targetModule.getRenderingLayouts()).thenReturn(new ArrayList<>());
        when(targetModule.getAllowedWITypes()).thenReturn(new ArrayList<>());
    }

    @Test
    void testMissingLayoutIsCopiedWithAllItsProperties() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "workItemLayouter");
        withProperties(sourceLayout, "fieldsAtStart", "id,title", "fieldsAtEnd", "status");
        IModule.IRenderingLayoutStruct targetLayout = mock(IModule.IRenderingLayoutStruct.class);
        when(targetModule.addRenderingLayout("Requirement", "requirement", "workItemLayouter")).thenReturn(targetLayout);

        DocumentLayoutMergeService.LayoutSyncResult result = service.copyMissingLayouts(sourceModule, targetModule, Set.of("requirement"));

        assertEquals(List.of("requirement"), result.copiedLayoutTypeIds());
        verify(targetLayout).setProperty("fieldsAtStart", "id,title");
        verify(targetLayout).setProperty("fieldsAtEnd", "status");
    }

    @Test
    void testExistingTargetLayoutIsNotTouched() {
        layout(sourceModule, "requirement", "Requirement", "workItemLayouter");
        layout(targetModule, "requirement", "Anforderung", "anotherLayouter");

        DocumentLayoutMergeService.LayoutSyncResult result = service.copyMissingLayouts(sourceModule, targetModule, Set.of("requirement"));

        assertTrue(result.copiedLayoutTypeIds().isEmpty());
        verify(targetModule, never()).addRenderingLayout(anyString(), anyString(), anyString());
    }

    @Test
    void testTypeWithoutSourceLayoutIsSkipped() {
        DocumentLayoutMergeService.LayoutSyncResult result = service.copyMissingLayouts(sourceModule, targetModule, Set.of("requirement"));

        assertTrue(result.copiedLayoutTypeIds().isEmpty());
        verify(targetModule, never()).addRenderingLayout(anyString(), anyString(), anyString());
    }

    @Test
    void testTypeIsAddedToTheListOfAllowedTypesTheDocumentHolds() {
        ITypeOpt allowedType = typeOpt("task");
        List<ITypeOpt> allowedTypes = new ArrayList<>(List.of(allowedType));
        when(targetModule.getAllowedWITypes()).thenReturn(allowedTypes);
        mockTypeEnum(targetModule, "requirement");

        List<String> allowedTypeIds = service.allowWorkItemTypes(targetModule, Set.of("requirement"));

        assertEquals(List.of("requirement"), allowedTypeIds);
        assertEquals(List.of("task", "requirement"), allowedTypes.stream().map(ITypeOpt::getId).toList());
        // 'allowedWITypes' is a list field, and a list field is never written as a whole
        verify(targetModule, never()).setValue(anyString(), any());
    }

    @Test
    void testAlreadyAllowedTypeIsNotAddedTwice() {
        ITypeOpt allowedType = typeOpt("requirement");
        List<ITypeOpt> allowedTypes = new ArrayList<>(List.of(allowedType));
        when(targetModule.getAllowedWITypes()).thenReturn(allowedTypes);

        assertTrue(service.allowWorkItemTypes(targetModule, Set.of("requirement")).isEmpty());
        assertEquals(1, allowedTypes.size());
    }

    @Test
    void testEmptyAllowedTypesMeanAllTypesAreAllowed() {
        assertTrue(service.allowWorkItemTypes(targetModule, Set.of("requirement")).isEmpty());
        verify(targetModule, never()).setValue(anyString(), any());
    }

    @Test
    void testLayoutWithoutALayouterIsNotCopied() {
        layout(sourceModule, "requirement", "Requirement", null);

        DocumentLayoutMergeService.LayoutSyncResult result = service.copyMissingLayouts(sourceModule, targetModule, Set.of("requirement"));

        assertTrue(result.copiedLayoutTypeIds().isEmpty());
        verify(targetModule, never()).addRenderingLayout(anyString(), anyString(), anyString());
    }

    @Test
    void testMergeCreatesALayoutOnlyTheSourceHas() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEnd", "status");
        IModule.IRenderingLayoutStruct createdLayout = mock(IModule.IRenderingLayoutStruct.class);
        when(targetModule.addRenderingLayout("Requirement", "requirement", "paragraph")).thenReturn(createdLayout);
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        verify(createdLayout).setProperty("fieldsAtEnd", "status");
        assertEquals(List.of("layout created"), descriptions(context.getMergeReport().getCreated()));
    }

    @Test
    void testMergeAllowsTheTypeOfACreatedLayout() {
        layout(sourceModule, "requirement", "Requirement", "paragraph");
        IModule.IRenderingLayoutStruct createdLayout = mock(IModule.IRenderingLayoutStruct.class);
        when(targetModule.addRenderingLayout(anyString(), anyString(), anyString())).thenReturn(createdLayout);
        ITypeOpt allowedType = typeOpt("task");
        List<ITypeOpt> allowedTypes = new ArrayList<>(List.of(allowedType));
        when(targetModule.getAllowedWITypes()).thenReturn(allowedTypes);
        mockTypeEnum(targetModule, "requirement");
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        assertEquals(List.of("task", "requirement"), allowedTypes.stream().map(ITypeOpt::getId).toList());
        assertEquals(List.of("type allowed in the document"), descriptions(context.getMergeReport().getModified()));
    }

    @Test
    void testMergeDoesNotCopyALayoutWithoutLayouter() {
        layout(sourceModule, "requirement", "Requirement", " ");
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        verify(targetModule, never()).addRenderingLayout(anyString(), anyString(), anyString());
        assertEquals(1, context.getMergeReport().getWarnings().size());
    }

    @Test
    void testMergeDeletesALayoutOnlyTheTargetHas() {
        layout(targetModule, "requirement", "Requirement", "paragraph");
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        assertTrue(targetModule.getRenderingLayouts().isEmpty());
        assertEquals(List.of("layout deleted"), descriptions(context.getMergeReport().getDeleted()));
    }

    @Test
    void testMergeKeepsALayoutAWorkItemUses() {
        layout(targetModule, "requirement", "Requirement", "paragraph");
        layout(targetModule, "task", "Task", "paragraph");
        AtomicReference<Text> page = withPage(targetModule, workItem("EL-1", "|layout=1"));
        Text pageBefore = page.get();
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("task")), context);

        assertEquals(List.of("requirement", "task"), targetModule.getRenderingLayouts().stream().map(IModule.IRenderingLayoutStruct::getType).toList());
        assertEquals(List.of("layout is used by work items of the document, it is not deleted"), descriptions(context.getMergeReport().getWarnings()));
        assertSame(pageBefore, page.get());
    }

    @Test
    void testAWorkItemWithoutLayoutParameterUsesTheFirstLayout() {
        layout(targetModule, "requirement", "Requirement", "paragraph");
        withPage(targetModule, workItem("EL-1", ""));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        assertEquals(1, targetModule.getRenderingLayouts().size());
        assertEquals(1, context.getMergeReport().getWarnings().size());
    }

    @Test
    void testAHeadingDoesNotKeepALayout() {
        layout(targetModule, "heading", "Heading", "title");
        layout(targetModule, "requirement", "Requirement", "paragraph");
        withPage(targetModule, workItem("EL-1", "") + "<h1 id=\"polarion_wiki macro name=module-workitem;params=id=EL-2|layout=1\"></h1>");
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        assertEquals(List.of("layout deleted"), descriptions(context.getMergeReport().getDeleted()));
    }

    @Test
    void testDeletingALayoutMovesTheReferencesToTheLayoutsAfterIt() {
        layout(targetModule, "heading", "Heading", "title");
        layout(targetModule, "requirement", "Requirement", "paragraph");
        layout(targetModule, "task", "Task", "paragraph");
        AtomicReference<Text> page = withPage(targetModule, workItem("EL-1", "") + workItem("EL-2", "|layout=2"));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        assertEquals(List.of("heading", "task"), targetModule.getRenderingLayouts().stream().map(IModule.IRenderingLayoutStruct::getType).toList());
        assertEquals(workItem("EL-1", "") + workItem("EL-2", "|layout=1"), page.get().getContent());
        assertEquals("text/html", page.get().getType());
        // IModule.setHomePageContent would put a line break after every part of the page
        verify(targetModule, never()).setHomePageContent(any());
    }

    @Test
    void testTwoDeletedLayoutsMoveTheReferencesTwice() {
        layout(targetModule, "heading", "Heading", "title");
        layout(targetModule, "requirement", "Requirement", "paragraph");
        layout(targetModule, "task", "Task", "paragraph");
        layout(targetModule, "issue", "Issue", "paragraph");
        AtomicReference<Text> page = withPage(targetModule, workItem("EL-1", "") + workItem("EL-4", "|layout=3"));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement"), selection("task")), context);

        assertEquals(List.of("heading", "issue"), targetModule.getRenderingLayouts().stream().map(IModule.IRenderingLayoutStruct::getType).toList());
        assertEquals(workItem("EL-1", "") + workItem("EL-4", "|layout=1"), page.get().getContent());
        assertEquals(2, context.getMergeReport().getDeleted().size());
    }

    @Test
    void testDeletingTheLastLayoutLeavesThePageAsItIs() {
        layout(targetModule, "heading", "Heading", "title");
        layout(targetModule, "requirement", "Requirement", "paragraph");
        withPage(targetModule, workItem("EL-1", ""));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        assertEquals(1, context.getMergeReport().getDeleted().size());
        verify(targetModule, never()).setValue(eq(IModule.KEY_HOMEPAGECONTENT), any());
    }

    @Test
    void testMergeWarnsIfNoDocumentHasTheLayout() {
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        assertEquals(1, context.getMergeReport().getWarnings().size());
    }

    @Test
    void testMergeSkipsASelectionWithoutType() {
        LayoutMergeSelection selection = selection(" ");
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        assertTrue(noEntries(context));
    }

    @Test
    void testMergeSetsTheLayouterAndTheTableFlag() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "section");
        withProperties(sourceLayout, "fieldsAtEndAsTable", "true");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        LayoutMergeSelection selection = selection("requirement");
        selection.setLayouter(true);
        selection.setFieldsAtEndAsTable(true);
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout).setLayouter("section");
        verify(targetLayout).setProperty("fieldsAtEndAsTable", "true");
        assertEquals(2, context.getMergeReport().getModified().size());
    }

    @Test
    void testMergeSetsTheLabelHiddenAndNoPageBreak() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirements", "paragraph");
        withProperties(sourceLayout, "hidden", "true");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "noPageBreak", "true");
        LayoutMergeSelection selection = selection("requirement");
        selection.setLabel(true);
        selection.setHidden(true);
        selection.setNoPageBreak(true);
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout).setLabel("Requirements");
        verify(targetLayout).setProperty("hidden", "true");
        verify(targetLayout).setProperty("noPageBreak", "false");
        assertEquals(3, context.getMergeReport().getModified().size());
    }

    @Test
    void testMergeLeavesUnselectedValuesAlone() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirements", "section");
        withProperties(sourceLayout, "hidden", "true", "noPageBreak", "true", "fieldsAtEndAsTable", "true");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        verify(targetLayout, never()).setLabel(anyString());
        verify(targetLayout, never()).setLayouter(anyString());
        verify(targetLayout, never()).setProperty(anyString(), any());
        assertTrue(noEntries(context));
    }

    @Test
    void testMergeLeavesEqualValuesAlone() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEndAsTable", "false", "fieldsAtStart", "id");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "fieldsAtStart", "id");
        LayoutMergeSelection selection = selection("requirement");
        selection.setLabel(true);
        selection.setLayouter(true);
        selection.setFieldsAtEndAsTable(true);
        selection.setHidden(true);
        selection.setNoPageBreak(true);
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout, never()).setLabel(anyString());
        verify(targetLayout, never()).setLayouter(anyString());
        verify(targetLayout, never()).setProperty(anyString(), any());
        assertTrue(noEntries(context));
    }

    @Test
    void testMergeKeepsTheTargetLayouterIfTheSourceHasNone() {
        layout(sourceModule, "requirement", "Requirement", null);
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        LayoutMergeSelection selection = selection("requirement");
        selection.setLayouter(true);
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout, never()).setLayouter(any());
        assertEquals(1, context.getMergeReport().getWarnings().size());
    }

    @Test
    void testMergeAppliesOnlyTheSelectedDifferences() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEnd", "a,b,c as image");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "fieldsAtEnd", "a, x,c,d,e");
        LayoutMergeSelection selection = selection("requirement");
        // b is added and d removed; x and e (removed) and c (modified) are not selected
        selection.setFields(List.of("fieldsAtEnd/b", "fieldsAtEnd/d"));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout).setProperty("fieldsAtEnd", "a,b,x,c,e");
        assertEquals(List.of("'fieldsAtEnd' set to 'a,b,x,c,e'"), descriptions(context.getMergeReport().getModified()));
    }

    @Test
    void testMergeAddsAFieldWithoutTouchingTheOthers() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEnd", "status,severity,linkedWorkItems,initialEstimate");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "fieldsAtEnd", "status,linkedWorkItems,initialEstimate,plannedIn");
        LayoutMergeSelection selection = selection("requirement");
        selection.setFields(List.of("fieldsAtEnd/severity"));

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), mergeContext());

        verify(targetLayout).setProperty("fieldsAtEnd", "status,severity,linkedWorkItems,initialEstimate,plannedIn");
    }

    @Test
    void testMergeMovesAField() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEnd", "status,severity as text,linkedWorkItems,initialEstimate");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "fieldsAtEnd", "status,linkedWorkItems,initialEstimate,severity");
        LayoutMergeSelection selection = selection("requirement");
        selection.setFields(List.of("fieldsAtEnd/severity"));

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), mergeContext());

        // The field is moved and takes the render style of the source along
        verify(targetLayout).setProperty("fieldsAtEnd", "status,severity as text,linkedWorkItems,initialEstimate");
    }

    @Test
    void testMergeIntoTheLeftDocumentAppliesTheDifferencesOfTheDiff() {
        // The diff aligned the left document (status,severity) against the right one (severity,status): severity moved.
        // Merging right to left, the right document is the source, but the selected key is still the one of that diff.
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEnd", "severity,status", "fieldsAtStart", "id");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "fieldsAtEnd", "status,severity,dueDate", "fieldsAtStart", "id,priority");
        LayoutMergeSelection selection = selection("requirement");
        selection.setFields(List.of("fieldsAtEnd/severity", "fieldsAtStart/priority"));
        DocumentsLayoutMergeContext context = new DocumentsLayoutMergeContext(MergeDirection.RIGHT_TO_LEFT, null, null);

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout).setProperty("fieldsAtEnd", "severity,status,dueDate");
        verify(targetLayout).setProperty("fieldsAtStart", "id");
        assertTrue(context.getMergeReport().getWarnings().isEmpty());
    }

    @Test
    void testMergeMovesAFieldFromTheStartToTheEnd() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEnd", "severity,status");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "fieldsAtStart", "id,status", "fieldsAtEnd", "severity");
        LayoutMergeSelection selection = selection("requirement");
        selection.setFields(List.of("fieldsAtEnd/status"));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout).setProperty("fieldsAtStart", "id");
        verify(targetLayout).setProperty("fieldsAtEnd", "severity,status");
        assertEquals(2, context.getMergeReport().getModified().size());
    }

    @Test
    void testMergeAddsSourceEntriesWithTheirRenderStyleAndFilter() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "sidebarWorkItemFields", "status,severity,linkedWorkItems:{relates_to} as linked-workitem-in-document");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "sidebarWorkItemFields", "status");
        LayoutMergeSelection selection = selection("requirement");
        selection.setFields(List.of("sidebarWorkItemFields/linkedWorkItems"));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout).setProperty("sidebarWorkItemFields", "status,linkedWorkItems:{relates_to} as linked-workitem-in-document");
    }

    @Test
    void testMergeRemovesTheLastEntryOfAList() {
        layout(sourceModule, "requirement", "Requirement", "paragraph");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "fieldsAtStart", "id");
        LayoutMergeSelection selection = selection("requirement");
        selection.setFields(List.of("fieldsAtStart/id"));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        verify(targetLayout).setProperty("fieldsAtStart", "");
    }

    @Test
    void testMergeWarnsAboutKeysWhichNameNoDifference() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtStart", "id");
        IModule.IRenderingLayoutStruct targetLayout = layout(targetModule, "requirement", "Requirement", "paragraph");
        withProperties(targetLayout, "fieldsAtStart", "id");
        LayoutMergeSelection selection = selection("requirement");
        // id is in both lists, unknown in none
        selection.setFields(List.of("fieldsAtStart/id", "fieldsAtStart/unknown"));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        assertEquals(List.of("'fieldsAtStart/id' is no difference of the layouts", "'fieldsAtStart/unknown' is no difference of the layouts"),
                descriptions(context.getMergeReport().getWarnings()));
        verify(targetLayout, never()).setProperty(anyString(), any());
    }

    @Test
    void testMergeWarnsAboutLinkRolesTheTargetProjectDoesNotKnow() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEnd", "linkedWorkItems:{relates_to;custom_role}");
        layout(targetModule, "requirement", "Requirement", "paragraph");
        mockLinkRoles(targetModule, "relates_to");
        LayoutMergeSelection selection = selection("requirement");
        selection.setFields(List.of("fieldsAtEnd/linkedWorkItems"));
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection), context);

        assertEquals(List.of("link role 'custom_role' does not exist in the target project"), descriptions(context.getMergeReport().getWarnings()));
        assertEquals(1, context.getMergeReport().getModified().size());
    }

    @Test
    void testCreatedLayoutIsCheckedForUnknownLinkRoles() {
        IModule.IRenderingLayoutStruct sourceLayout = layout(sourceModule, "requirement", "Requirement", "paragraph");
        withProperties(sourceLayout, "fieldsAtEnd", "linkedWorkItems:{custom_role}", "sidebarWorkItemFields", "linkedWorkItems:{custom_role}");
        IModule.IRenderingLayoutStruct createdLayout = mock(IModule.IRenderingLayoutStruct.class);
        when(targetModule.addRenderingLayout(anyString(), anyString(), anyString())).thenReturn(createdLayout);
        mockLinkRoles(targetModule);
        DocumentsLayoutMergeContext context = mergeContext();

        service.mergeLayouts(sourceModule, targetModule, List.of(selection("requirement")), context);

        verify(createdLayout, times(2)).setProperty(anyString(), anyString());
        assertEquals(List.of("link role 'custom_role' does not exist in the target project"), descriptions(context.getMergeReport().getWarnings()));
    }

    private static String workItem(String id, String parameters) {
        return "<div id=\"polarion_wiki macro name=module-workitem;params=id=" + id + parameters + "\"></div>";
    }

    /**
     * The page of the module, which returns what was last written into it.
     */
    private static AtomicReference<Text> withPage(IModule module, String content) {
        AtomicReference<Text> page = new AtomicReference<>(Text.html(content));
        when(module.getHomePageContent()).thenAnswer(invocation -> page.get());
        doAnswer(invocation -> {
            page.set(invocation.getArgument(1));
            return null;
        }).when(module).setValue(eq(IModule.KEY_HOMEPAGECONTENT), any());
        return page;
    }

    private static DocumentsLayoutMergeContext mergeContext() {
        return new DocumentsLayoutMergeContext(MergeDirection.LEFT_TO_RIGHT, null, null);
    }

    private static LayoutMergeSelection selection(String typeId) {
        return LayoutMergeSelection.builder().typeId(typeId).build();
    }

    private static boolean noEntries(DocumentsLayoutMergeContext context) {
        return Arrays.stream(MergeReport.OperationResultType.values()).allMatch(type -> context.getMergeReport().getEntriesByType(type).isEmpty());
    }

    private static List<String> descriptions(List<MergeReportEntry> entries) {
        return entries.stream().map(MergeReportEntry::getDescription).toList();
    }

    @SuppressWarnings("unchecked")
    private void mockLinkRoles(IModule module, String... knownRoleIds) {
        ITrackerProject project = mock(ITrackerProject.class);
        IEnumeration<ILinkRoleOpt> linkRoles = mock(IEnumeration.class);
        when(module.getProject()).thenReturn(project);
        when(project.getWorkItemLinkRoleEnum()).thenReturn(linkRoles);
        ILinkRoleOpt phantom = mock(ILinkRoleOpt.class);
        when(phantom.isPhantom()).thenReturn(true);
        when(linkRoles.wrapOption(anyString())).thenReturn(phantom);
        for (String roleId : knownRoleIds) {
            ILinkRoleOpt role = mock(ILinkRoleOpt.class);
            when(linkRoles.wrapOption(roleId)).thenReturn(role);
        }
    }

    private IModule.IRenderingLayoutStruct layout(IModule module, String typeId, String label, String layouter) {
        IModule.IRenderingLayoutStruct layout = mock(IModule.IRenderingLayoutStruct.class);
        when(layout.getType()).thenReturn(typeId);
        when(layout.getLabel()).thenReturn(label);
        when(layout.getLayouter()).thenReturn(layouter);
        module.getRenderingLayouts().add(layout);
        return layout;
    }

    private void withProperties(IModule.IRenderingLayoutStruct layout, String... keysAndValues) {
        if (keysAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("A property is a key and a value, so an even number of values is expected");
        }
        List<IStructure> properties = new ArrayList<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            IStructure property = mock(IStructure.class);
            when(property.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES_KEY)).thenReturn(keysAndValues[i]);
            when(property.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES_VALUE)).thenReturn(keysAndValues[i + 1]);
            properties.add(property);
        }
        when(layout.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES)).thenReturn(properties);
    }

    private ITypeOpt typeOpt(String id) {
        ITypeOpt type = mock(ITypeOpt.class);
        when(type.getId()).thenReturn(id);
        return type;
    }

    @SuppressWarnings("unchecked")
    private void mockTypeEnum(IModule module, String typeId) {
        ITrackerProject project = mock(ITrackerProject.class);
        IEnumeration<ITypeOpt> typeEnum = mock(IEnumeration.class);
        when(module.getProject()).thenReturn(project);
        when(project.getWorkItemTypeEnum()).thenReturn(typeEnum);
        ITypeOpt wrapped = typeOpt(typeId);
        when(typeEnum.wrapOption(typeId)).thenReturn(wrapped);
    }
}
