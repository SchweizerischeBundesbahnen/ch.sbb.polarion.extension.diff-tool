package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutDiffStatus;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutFieldPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutsPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemField;
import ch.sbb.polarion.extension.generic.fields.model.FieldMetadata;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.ITrackerProject;
import com.polarion.alm.tracker.model.ITypeOpt;
import com.polarion.alm.tracker.model.IWorkItem;
import com.polarion.platform.persistence.IEnumeration;
import com.polarion.platform.persistence.model.IStructure;
import com.polarion.subterra.base.data.identification.IContextId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DocumentLayoutDiffServiceTest {

    private PolarionService polarionService;
    private DocumentLayoutDiffService service;
    private IModule leftModule;
    private IModule rightModule;

    @BeforeEach
    void init() {
        polarionService = mock(PolarionService.class);
        service = new DocumentLayoutDiffService(polarionService);
        leftModule = module("left");
        rightModule = module("right");
    }

    @Test
    void testLayoutsArePairedByTypeInSourceOrder() {
        layout(leftModule, "task", "paragraph");
        layout(leftModule, "requirement", "section");
        layout(rightModule, "requirement", "section");
        layout(rightModule, "testCase", "titleTestSteps");

        List<LayoutsPair> pairs = service.diffLayouts(leftModule, rightModule);

        assertEquals(List.of("task", "requirement", "testCase"), pairs.stream().map(LayoutsPair::getTypeId).toList());
        assertTrue(pairs.get(0).isLeftPresent());
        assertFalse(pairs.get(0).isRightPresent());
        assertTrue(pairs.get(1).isLeftPresent());
        assertTrue(pairs.get(1).isRightPresent());
        assertFalse(pairs.get(2).isLeftPresent());
        assertTrue(pairs.get(2).isRightPresent());
    }

    @Test
    void testATargetOnlyLayoutKeepsItsPlaceAmongItsNeighbors() {
        layout(leftModule, "type1", "paragraph");
        layout(leftModule, "type3", "paragraph");
        layout(rightModule, "type1", "paragraph");
        layout(rightModule, "type2", "paragraph");
        layout(rightModule, "type3", "paragraph");

        List<LayoutsPair> pairs = service.diffLayouts(leftModule, rightModule);

        assertEquals(List.of("type1", "type2", "type3"), pairs.stream().map(LayoutsPair::getTypeId).toList());
        assertFalse(pairs.get(1).isLeftPresent());
        assertTrue(pairs.get(1).isRightPresent());
    }

    @Test
    void testTypeOrderOfBothDocuments() {
        // Target only at the start and at the end
        assertEquals(List.of("x", "a", "b", "y"), DocumentLayoutDiffService.typeOrder(List.of("a", "b"), List.of("x", "a", "b", "y")));
        // Source only first, then target only, in the same gap
        assertEquals(List.of("a", "s", "t", "b"), DocumentLayoutDiffService.typeOrder(List.of("a", "s", "b"), List.of("a", "t", "b")));
        // Nothing in common
        assertEquals(List.of("a", "b", "c"), DocumentLayoutDiffService.typeOrder(List.of("a", "b"), List.of("c")));
        // Types in another order: the source order wins, a target-only type follows the common type before it there
        assertEquals(List.of("t", "a", "b", "u"), DocumentLayoutDiffService.typeOrder(List.of("a", "b"), List.of("t", "b", "u", "a")));
        // Source only before the first common type, and target only before it too
        assertEquals(List.of("s", "t", "a"), DocumentLayoutDiffService.typeOrder(List.of("s", "a"), List.of("t", "a")));
        assertEquals(List.of(), DocumentLayoutDiffService.typeOrder(List.of(), List.of()));
    }

    @Test
    void testLayoutsWithoutTypeAndLaterLayoutsOfATypeAreIgnored() {
        layout(leftModule, " ", "paragraph");
        layout(leftModule, null, "paragraph");
        IModule.IRenderingLayoutStruct first = layout(leftModule, "task", "paragraph");
        layout(leftModule, "task", "section");

        Map<String, IModule.IRenderingLayoutStruct> layouts = service.layoutsByType(leftModule);

        assertEquals(Map.of("task", first), layouts);
    }

    @Test
    void testFieldsAreMatchedByField() {
        IModule.IRenderingLayoutStruct left = layout(leftModule, "requirement", "paragraph");
        withProperties(left, "fieldsAtEnd", "severity,status,priority,linkedWorkItems");
        IModule.IRenderingLayoutStruct right = layout(rightModule, "requirement", "paragraph");
        withProperties(right, "fieldsAtEnd", "severity, title,priority as image,linkedWorkItems,dueDate,resolution");

        List<LayoutFieldPair> fields = service.diffLayouts(leftModule, rightModule).get(0).getFieldsAtEnd();

        assertEquals(List.of(LayoutDiffStatus.SAME, LayoutDiffStatus.ADDED, LayoutDiffStatus.REMOVED, LayoutDiffStatus.MODIFIED, LayoutDiffStatus.SAME,
                LayoutDiffStatus.REMOVED, LayoutDiffStatus.REMOVED), fields.stream().map(LayoutFieldPair::getStatus).toList());
        assertEquals(Arrays.asList(0, 1, null, 2, 3, null, null), fields.stream().map(LayoutFieldPair::getLeftPosition).toList());
        assertEquals(Arrays.asList(0, null, 1, 2, 3, 4, 5), fields.stream().map(LayoutFieldPair::getRightPosition).toList());
        assertEquals("fieldsAtEnd/status", fields.get(1).getKey());
        assertNull(fields.get(1).getRightField());
        assertEquals("title", fields.get(2).getRightField().getFieldId());
        assertEquals("priority as image", fields.get(3).getRightField().getToken());
        assertEquals("image", fields.get(3).getRightField().getRenderType());
        assertTrue(fields.get(3).isModified());
    }

    @Test
    void testFieldMovedFromTheStartToTheEnd() {
        IModule.IRenderingLayoutStruct left = layout(leftModule, "requirement", "paragraph");
        withProperties(left, "fieldsAtStart", "id,status", "sidebarWorkItemFields", "assignee");
        IModule.IRenderingLayoutStruct right = layout(rightModule, "requirement", "paragraph");
        withProperties(right, "fieldsAtStart", "id,assignee", "fieldsAtEnd", "status");

        LayoutsPair pair = service.diffLayouts(leftModule, rightModule).get(0);

        LayoutFieldPair movedFrom = pair.getFieldsAtStart().get(1);
        LayoutFieldPair movedTo = pair.getFieldsAtEnd().get(0);
        assertEquals(LayoutDiffStatus.MOVED, movedFrom.getStatus());
        assertEquals("fieldsAtEnd", movedFrom.getMovedGroup());
        assertEquals(LayoutDiffStatus.MOVED, movedTo.getStatus());
        assertEquals("fieldsAtStart", movedTo.getMovedGroup());
        assertEquals(movedFrom.getKey(), movedTo.getKey());
        // The sidebar is a list of its own: a field is not moved between it and the others
        assertEquals(LayoutDiffStatus.REMOVED, pair.getFieldsAtStart().get(2).getStatus());
        assertEquals(LayoutDiffStatus.ADDED, pair.getSidebarFields().get(0).getStatus());
    }

    @Test
    void testSourceOnlyFieldsAreAdded() {
        IModule.IRenderingLayoutStruct left = layout(leftModule, "requirement", "paragraph");
        withProperties(left, "fieldsAtStart", "id,status", "sidebarWorkItemFields", "linkedWorkItems:{relates_to}");
        layout(rightModule, "requirement", "paragraph");

        LayoutsPair pair = service.diffLayouts(leftModule, rightModule).get(0);

        assertEquals(List.of(LayoutDiffStatus.ADDED, LayoutDiffStatus.ADDED), pair.getFieldsAtStart().stream().map(LayoutFieldPair::getStatus).toList());
        assertTrue(pair.getFieldsAtEnd().isEmpty());
        assertEquals(LayoutDiffStatus.ADDED, pair.getSidebarFields().get(0).getStatus());
        assertEquals(Set.of("relates_to"), pair.getSidebarFields().get(0).getLeftField().getLinkRoles());
    }

    @Test
    void testLinkRoleFilterChangeIsAModification() {
        IModule.IRenderingLayoutStruct left = layout(leftModule, "requirement", "paragraph");
        withProperties(left, "fieldsAtEnd", "linkedWorkItems:{a;b}");
        IModule.IRenderingLayoutStruct right = layout(rightModule, "requirement", "paragraph");
        withProperties(right, "fieldsAtEnd", "linkedWorkItems");

        LayoutFieldPair field = service.diffLayouts(leftModule, rightModule).get(0).getFieldsAtEnd().get(0);

        assertEquals(LayoutDiffStatus.MODIFIED, field.getStatus());
        assertNull(field.getRightField().getLinkRoles());
    }

    @Test
    void testScalarValues() {
        IModule.IRenderingLayoutStruct left = layout(leftModule, "requirement", "paragraph");
        withProperties(left, "fieldsAtEndAsTable", "TRUE");
        layout(rightModule, "requirement", "section");

        LayoutsPair pair = service.diffLayouts(leftModule, rightModule).get(0);

        assertEquals("paragraph", pair.getLayouter().getLeft());
        assertEquals("section", pair.getLayouter().getRight());
        assertEquals(LayoutDiffStatus.MODIFIED, pair.getLayouter().getStatus());
        assertEquals("true", pair.getFieldsAtEndAsTable().getLeft());
        assertEquals("false", pair.getFieldsAtEndAsTable().getRight());
        assertEquals(LayoutDiffStatus.MODIFIED, pair.getFieldsAtEndAsTable().getStatus());
    }

    @Test
    void testLabelHiddenAndNoPageBreak() {
        IModule.IRenderingLayoutStruct left = layout(leftModule, "requirement", "paragraph");
        when(left.getLabel()).thenReturn("Requirement");
        withProperties(left, "hidden", "true", "noPageBreak", null);
        IModule.IRenderingLayoutStruct right = layout(rightModule, "requirement", "paragraph");
        when(right.getLabel()).thenReturn("Requirements");
        withProperties(right, "hidden", null);

        LayoutsPair pair = service.diffLayouts(leftModule, rightModule).get(0);

        assertEquals("Requirement", pair.getLabel().getLeft());
        assertEquals("Requirements", pair.getLabel().getRight());
        assertEquals(LayoutDiffStatus.MODIFIED, pair.getLabel().getStatus());
        assertEquals("true", pair.getHidden().getLeft());
        assertEquals("false", pair.getHidden().getRight());
        assertEquals(LayoutDiffStatus.MODIFIED, pair.getHidden().getStatus());
        // A key without a value is off, as an absent one
        assertEquals("false", pair.getNoPageBreak().getLeft());
        assertEquals(LayoutDiffStatus.SAME, pair.getNoPageBreak().getStatus());
    }

    @Test
    void testAbsentTablePropertyEqualsFalse() {
        IModule.IRenderingLayoutStruct left = layout(leftModule, "requirement", "paragraph");
        withProperties(left, "fieldsAtEndAsTable", "false");
        layout(rightModule, "requirement", "paragraph");

        LayoutsPair pair = service.diffLayouts(leftModule, rightModule).get(0);

        assertEquals(LayoutDiffStatus.SAME, pair.getLayouter().getStatus());
        assertEquals(LayoutDiffStatus.SAME, pair.getFieldsAtEndAsTable().getStatus());
    }

    @Test
    void testUnpairedTargetLayoutIsRemovedEntirely() {
        IModule.IRenderingLayoutStruct right = layout(rightModule, "requirement", "section");
        withProperties(right, "fieldsAtStart", "id");

        LayoutsPair pair = service.diffLayouts(leftModule, rightModule).get(0);

        assertEquals(LayoutDiffStatus.REMOVED, pair.getLayouter().getStatus());
        assertNull(pair.getLayouter().getLeft());
        assertEquals(LayoutDiffStatus.REMOVED, pair.getFieldsAtEndAsTable().getStatus());
        assertEquals(LayoutDiffStatus.REMOVED, pair.getLabel().getStatus());
        assertEquals(LayoutDiffStatus.REMOVED, pair.getHidden().getStatus());
        assertEquals(LayoutDiffStatus.REMOVED, pair.getNoPageBreak().getStatus());
        assertEquals(LayoutDiffStatus.REMOVED, pair.getFieldsAtStart().get(0).getStatus());
    }

    @Test
    void testFieldAndTypeNamesComeFromTheDocumentsProject() {
        IModule.IRenderingLayoutStruct left = layout(leftModule, "requirement", "paragraph");
        withProperties(left, "fieldsAtStart", "status,customField,unknown");
        IModule.IRenderingLayoutStruct right = layout(rightModule, "requirement", "paragraph");
        withProperties(right, "fieldsAtStart", "status,customField");
        WorkItemField status = WorkItemField.builder().key("status").name("Status").build();
        FieldMetadata customField = field("customField", "Custom Field");
        FieldMetadata rightCustomField = field("customField", "Other Custom Field");
        IContextId leftContext = leftModule.getProject().getContextId();
        IContextId rightContext = rightModule.getProject().getContextId();
        when(polarionService.getStandardFields()).thenReturn(List.of(status));
        when(polarionService.getCustomFields(IWorkItem.PROTO, leftContext, "requirement")).thenReturn(Set.of(customField));
        when(polarionService.getCustomFields(IWorkItem.PROTO, rightContext, "requirement")).thenReturn(Set.of(rightCustomField));
        ITypeOpt type = mock(ITypeOpt.class);
        when(type.getName()).thenReturn("Requirement");
        when(leftModule.getProject().getWorkItemTypeEnum().wrapOption("requirement")).thenReturn(type);

        LayoutsPair pair = service.diffLayouts(leftModule, rightModule).get(0);

        assertEquals("Requirement", pair.getTypeName());
        List<LayoutFieldPair> fields = pair.getFieldsAtStart();
        assertEquals("Status", fields.get(0).getLeftField().getName());
        assertEquals("Status", fields.get(0).getRightField().getName());
        assertEquals("Custom Field", fields.get(1).getLeftField().getName());
        assertEquals("Other Custom Field", fields.get(1).getRightField().getName());
        assertNull(fields.get(2).getLeftField().getName());
    }

    @Test
    void testTypeNameFallsBackToItsId() {
        layout(leftModule, "requirement", "paragraph");
        ITypeOpt phantom = mock(ITypeOpt.class);
        when(phantom.isPhantom()).thenReturn(true);
        when(phantom.getName()).thenReturn("requirement");
        when(leftModule.getProject().getWorkItemTypeEnum().wrapOption(anyString())).thenReturn(phantom);

        assertEquals("requirement", service.diffLayouts(leftModule, rightModule).get(0).getTypeName());
    }

    @Test
    void testDocumentWithoutLayouts() {
        when(leftModule.getRenderingLayouts()).thenReturn(null);

        assertTrue(service.diffLayouts(leftModule, rightModule).isEmpty());
    }

    private IModule module(String name) {
        IModule module = mock(IModule.class);
        ITrackerProject project = mock(ITrackerProject.class);
        IContextId contextId = mock(IContextId.class, name);
        @SuppressWarnings("unchecked")
        IEnumeration<ITypeOpt> types = mock(IEnumeration.class);
        when(project.getContextId()).thenReturn(contextId);
        when(project.getWorkItemTypeEnum()).thenReturn(types);
        when(module.getProject()).thenReturn(project);
        when(module.getRenderingLayouts()).thenReturn(new ArrayList<>());
        when(polarionService.getCustomFields(eq(IWorkItem.PROTO), eq(contextId), any())).thenReturn(Set.of());
        return module;
    }

    private IModule.IRenderingLayoutStruct layout(IModule module, String typeId, String layouter) {
        IModule.IRenderingLayoutStruct layout = mock(IModule.IRenderingLayoutStruct.class);
        when(layout.getType()).thenReturn(typeId);
        when(layout.getLayouter()).thenReturn(layouter);
        module.getRenderingLayouts().add(layout);
        return layout;
    }

    private void withProperties(IModule.IRenderingLayoutStruct layout, String... keysAndValues) {
        assertEquals(0, keysAndValues.length % 2, "Properties are given as key and value pairs");
        List<IStructure> properties = new ArrayList<>();
        for (int i = 0; i + 1 < keysAndValues.length; i += 2) {
            IStructure property = mock(IStructure.class);
            when(property.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES_KEY)).thenReturn(keysAndValues[i]);
            when(property.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES_VALUE)).thenReturn(keysAndValues[i + 1]);
            properties.add(property);
        }
        when(layout.getValue(IModule.IRenderingLayoutStruct.KEY_PROPERTIES)).thenReturn(properties);
    }

    private static FieldMetadata field(String id, String label) {
        return FieldMetadata.builder().id(id).label(label).build();
    }
}
