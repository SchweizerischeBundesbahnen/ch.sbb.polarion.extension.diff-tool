package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.BaseDocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentDuplicateParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.HandleReferencesType;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DiffField;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel;
import ch.sbb.polarion.extension.diff_tool.service.cleaners.ListFieldCleaner;
import ch.sbb.polarion.extension.diff_tool.service.cleaners.NonListFieldCleaner;
import ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource;
import ch.sbb.polarion.extension.generic.exception.ObjectNotFoundException;
import com.polarion.alm.projects.IProjectService;
import com.polarion.alm.projects.model.IProject;
import com.polarion.alm.projects.model.IUser;
import com.polarion.alm.shared.api.transaction.RunnableInWriteTransaction;
import com.polarion.alm.shared.api.transaction.TransactionalExecutor;
import com.polarion.alm.shared.api.transaction.internal.InternalWriteTransaction;
import com.polarion.alm.tracker.ITrackerService;
import com.polarion.alm.tracker.model.IApprovalStruct;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.IModuleComment;
import com.polarion.alm.tracker.model.ITypeOpt;
import com.polarion.alm.tracker.model.IWorkItem;
import com.polarion.core.util.types.Text;
import com.polarion.platform.persistence.model.IPObjectList;
import com.polarion.platform.persistence.ICustomFieldsService;
import com.polarion.platform.persistence.IDataService;
import com.polarion.platform.persistence.model.IPObject;
import com.polarion.platform.persistence.model.IPrototype;
import com.polarion.platform.security.ISecurityService;
import com.polarion.subterra.base.data.identification.IContextId;
import com.polarion.subterra.base.data.identification.IObjectId;
import com.polarion.subterra.base.data.model.ICustomField;
import com.polarion.subterra.base.data.model.IListType;
import com.polarion.subterra.base.data.model.IType;
import lombok.SneakyThrows;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.eq;

@ExtendWith(MockitoExtension.class)
class DocumentCopyServiceTest {

    private static final AtomicInteger WORK_ITEM_IDS = new AtomicInteger();

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private ITrackerService trackerService;

    private PolarionService polarionService;

    private DocumentCopyService copyService;

    private MergeService mergeService;

    @Mock
    private IProjectService projectService;

    @Mock
    private ISecurityService securityService;

    @Mock
    private InternalWriteTransaction internalWriteTransactionMock;

    private MockedStatic<TransactionalExecutor> transactionalExecutorMockedStatic;

    private MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache;

    @BeforeEach
    void init() {
        polarionService = spy(new PolarionService(trackerService, projectService, securityService, null, null));
        mergeService = mock(MergeService.class);
        copyService = spy(new DocumentCopyService(polarionService, mergeService));

        mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class);
        WorkItemsDiffModel cachedModel = mock(WorkItemsDiffModel.class);
        mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), nullable(String.class))).thenReturn(cachedModel);

        transactionalExecutorMockedStatic = Mockito.mockStatic(TransactionalExecutor.class);
        internalWriteTransactionMock = mock(InternalWriteTransaction.class);
        transactionalExecutorMockedStatic.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(invocation -> {
            RunnableInWriteTransaction<?> runnable = invocation.getArgument(0);
            return runnable.run(internalWriteTransactionMock);
        });
        transactionalExecutorMockedStatic.when(TransactionalExecutor::currentTransaction).thenReturn(internalWriteTransactionMock);
    }

    @AfterEach
    void tearDown() {
        mockModelCache.close();
        transactionalExecutorMockedStatic.close();
    }

    @Test
    @SneakyThrows
    void testCreateDocumentDuplicate() {
        when(trackerService.getFolderManager().existFolder(anyString(), anyString())).thenReturn(true);

        IModule module = mock(IModule.class, RETURNS_DEEP_STUBS);
        List<IWorkItem> externalWorkItems = List.of(mock(IWorkItem.class));
        when(module.getExternalWorkItems()).thenReturn(externalWorkItems);
        when(trackerService.getModuleManager().duplicate(any(), any(), any(), any(), nullable(ILinkRoleOpt.class), isNull(), isNull(), isNull(), isNull())).thenReturn(module);

        BaseDocumentIdentifier targetDocumentIdentifier = mock(BaseDocumentIdentifier.class);
        when(targetDocumentIdentifier.getProjectId()).thenReturn("targetProjectId");
        when(targetDocumentIdentifier.getName()).thenReturn("targetModuleName");
        when(targetDocumentIdentifier.getSpaceId()).thenReturn("targetSpaceId");

        IProject sourceProject = mock(IProject.class);
        IProject targetProject = mock(IProject.class);
        when(projectService.getProject("srcProj")).thenReturn(sourceProject);
        when(projectService.getProject("targetProjectId")).thenReturn(targetProject);

        DocumentDuplicateParams duplicateParams = new DocumentDuplicateParams(targetDocumentIdentifier, "targetTitle", "linkRoleId", "configName", HandleReferencesType.DEFAULT, false);

        IModule sourceModule = mock(IModule.class, RETURNS_DEEP_STUBS);
        when(trackerService.getModuleManager().getModule(eq(sourceProject), any())).thenReturn(sourceModule);
        IDataService sourceModuleDataService = mock(IDataService.class);
        when(sourceModuleDataService.getVersionedInstance(any(IObjectId.class), anyString())).thenReturn(sourceModule);
        when(sourceModule.getDataSvc()).thenReturn(sourceModuleDataService);
        IObjectId objectId = mock(IObjectId.class);
        when(sourceModule.getObjectId()).thenReturn(objectId);

        IModule existingModule = mock(IModule.class);
        when(existingModule.isUnresolvable()).thenReturn(false);
        when(trackerService.getModuleManager().getModule(eq(targetProject), any())).thenReturn(existingModule);

        when(trackerService.getDataService().getPrototype(IWorkItem.PROTO).getKeyNames()).thenReturn(List.of());

        // attempt to copy on top of existing module
        Exception exception = assertThrows(IllegalStateException.class, () ->
                copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", "123", duplicateParams));
        assertEquals("Document 'targetModuleName' already exists in project 'targetProjectId' and space 'targetSpaceId'", exception.getMessage());

        when(existingModule.isUnresolvable()).thenReturn(true);

        duplicateParams.setTargetDocumentTitle("");
        // empty doc title
        exception = assertThrows(IllegalArgumentException.class, () ->
                copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", "123", duplicateParams));
        assertEquals("Target 'documentName' should be provided", exception.getMessage());
        duplicateParams.setTargetDocumentTitle("title");

        // attempt to use unknown link role
        exception = assertThrows(IllegalArgumentException.class, () ->
                copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", "123", duplicateParams));
        assertEquals("No link role could be found by ID 'linkRoleId'", exception.getMessage());

        // now let's omit the link role
        duplicateParams.setLinkRoleId(null);

        when(polarionService.getTrackerService().getFolderManager().existFolder(anyString(), anyString())).thenReturn(false);
        assertDoesNotThrow(() ->
                copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", "123", duplicateParams));
        verify(copyService, times(0)).fixLinksInRichTextFields(any(), any(), nullable(String.class), any());
        verify(trackerService.getFolderManager(), times(1)).createFolder(nullable(String.class), nullable(String.class), nullable(String.class));
        // copyDocumentComments is false, so comments should not be copied
        verify(copyService, never()).copyModuleComments(any(), any());

        // provide link role + make it available
        duplicateParams.setLinkRoleId("linkRoleId");
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(linkRole.getId()).thenReturn("linkRoleId");
        doReturn(linkRole).when(polarionService).getLinkRoleById(anyString(), any());

        assertDoesNotThrow(() ->
                copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", "123", duplicateParams));
        verify(copyService, times(1)).fixLinksInRichTextFields(any(), any(), nullable(String.class), any());
        // still no comment copying since copyDocumentComments is false
        verify(copyService, never()).copyModuleComments(any(), any());

        // now enable copying comments
        duplicateParams.setCopyDocumentComments(true);
        List<DocumentCopyService.WorkItemCopy> workItemCopies = List.of(new DocumentCopyService.WorkItemCopy(mock(IWorkItem.class), mock(IWorkItem.class)));
        doReturn(workItemCopies).when(copyService).pairWithCopies(sourceModule, module);
        clearInvocations(mergeService);
        assertDoesNotThrow(() ->
                copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", "123", duplicateParams));
        verify(copyService, times(1)).copyModuleComments(sourceModule, module);
        // the work items are paired before handling the references can change the structure of the duplicate,
        // and their comment markers are written right before the clean-up, in its transaction
        InOrder order = inOrder(copyService, mergeService);
        order.verify(copyService).pairWithCopies(sourceModule, module);
        order.verify(mergeService).fixReferencedWorkItem(any(), eq(module), any(), any());
        order.verify(copyService).copyModuleComments(sourceModule, module);
        order.verify(copyService).copyCommentMarkersIntoWorkItems(eq(module), any(), any(), eq(workItemCopies));
        // once for the fields which are no lists, once for the list fields
        order.verify(copyService, times(2)).cleanUpFields(eq(module), any(), any(), any());

        when(module.getLastRevision()).thenReturn("42");
        DocumentIdentifier result = copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", "123", duplicateParams);
        assertEquals("42", result.getModuleXmlRevision());

        // the created document is returned without a revision when Polarion cannot find its history yet
        when(module.getLastRevision()).thenThrow(new RuntimeException("UnknownObjectException"));
        result = copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", "123", duplicateParams);
        assertEquals("targetProjectId", result.getProjectId());
        assertNull(result.getModuleXmlRevision());
    }

    @Test
    void testAMissingTargetProjectIsNotFoundAndNoSpaceIsCreated() {
        IProject targetProject = mock(IProject.class);
        when(targetProject.isUnresolvable()).thenReturn(true);
        when(projectService.getProject("missingProject")).thenReturn(targetProject);

        BaseDocumentIdentifier targetDocumentIdentifier = new BaseDocumentIdentifier("missingProject", "targetSpaceId", "targetModuleName");
        DocumentDuplicateParams duplicateParams = new DocumentDuplicateParams(targetDocumentIdentifier, "targetTitle", null, "configName", HandleReferencesType.DEFAULT, false);

        ObjectNotFoundException exception = assertThrows(ObjectNotFoundException.class, () ->
                copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", null, duplicateParams));
        assertEquals("Project 'missingProject' not found", exception.getMessage());
        verify(trackerService.getFolderManager(), never()).createFolder(nullable(String.class), nullable(String.class), nullable(String.class));
    }

    @Test
    void testAMissingSourceDocumentIsNotFoundAndNoSpaceIsCreated() {
        IProject sourceProject = mock(IProject.class);
        IProject targetProject = mock(IProject.class);
        when(projectService.getProject("srcProj")).thenReturn(sourceProject);
        when(projectService.getProject("targetProjectId")).thenReturn(targetProject);

        IModule missingModule = mock(IModule.class);
        when(missingModule.isUnresolvable()).thenReturn(true);
        when(trackerService.getModuleManager().getModule(any(IProject.class), any())).thenReturn(missingModule);

        BaseDocumentIdentifier targetDocumentIdentifier = new BaseDocumentIdentifier("targetProjectId", "targetSpaceId", "targetModuleName");
        DocumentDuplicateParams duplicateParams = new DocumentDuplicateParams(targetDocumentIdentifier, "targetTitle", null, "configName", HandleReferencesType.DEFAULT, false);

        ObjectNotFoundException exception = assertThrows(ObjectNotFoundException.class, () ->
                copyService.createDocumentDuplicate("srcProj", "srcSpace", "srcDocName", null, duplicateParams));
        assertEquals("Document 'srcDocName' not found in space 'srcSpace' of project 'srcProj'", exception.getMessage());
        verify(trackerService.getFolderManager(), never()).createFolder(nullable(String.class), nullable(String.class), nullable(String.class));
    }

    @Test
    void testFixLinksInRichTextFields() {
        IModule targetModule = mock(IModule.class, RETURNS_DEEP_STUBS);
        DiffField diffField = mock(DiffField.class);
        when(diffField.getKey()).thenReturn("richTextField");

        IWorkItem workItem = mock(IWorkItem.class, RETURNS_DEEP_STUBS);
        when(targetModule.getExternalWorkItems()).thenReturn(List.of());
        when(targetModule.getAllWorkItems()).thenReturn(List.of(workItem));

        when(workItem.getCustomField("richTextField")).thenReturn(Text.html("richTextField"));

        IWorkItem pairedWorkItem = mock(IWorkItem.class, RETURNS_DEEP_STUBS);
        doReturn(List.of(pairedWorkItem)).when(polarionService).getPairedWorkItems(any(), anyString(), anyString());

        copyService.fixLinksInRichTextFields(targetModule, "sourceProject", "linkRole", List.of(diffField));

        verify(polarionService).setFieldValue(workItem, "richTextField", Text.html("richTextField"));
    }

    @Test
    void testCommentMarkersInTheFieldsOfDuplicatedWorkItemsArePointedAtTheCopiedComments() {
        IModule targetModule = mock(IModule.class);
        IWorkItem commentedWorkItem = mock(IWorkItem.class);
        IWorkItem uncommentedWorkItem = mock(IWorkItem.class);
        IWorkItem referencedWorkItem = mock(IWorkItem.class);
        when(targetModule.getExternalWorkItems()).thenReturn(List.of(referencedWorkItem));
        when(targetModule.getAllWorkItems()).thenReturn(List.of(commentedWorkItem, uncommentedWorkItem, referencedWorkItem));
        doReturn(Text.html("<p>a<span id=\"polarion-comment:5\"></span>b</p>")).when(polarionService).getFieldValue(commentedWorkItem, "description");
        doReturn(Text.html("<p>no comments</p>")).when(polarionService).getFieldValue(uncommentedWorkItem, "description");
        doNothing().when(polarionService).setFieldValue(any(), anyString(), any());
        List<DiffField> fields = List.of(DiffField.builder().key("description").build());

        copyService.remapCommentMarkersInWorkItems(targetModule, Map.of("5", "50"), fields);

        verify(polarionService).setFieldValue(commentedWorkItem, "description", Text.html("<p>a<span id=\"polarion-comment:50\"></span>b</p>"));
        verify(commentedWorkItem).save();
        verify(uncommentedWorkItem, never()).save();
        // its markers name the comments of the document it belongs to
        verify(polarionService, never()).getFieldValue(eq(referencedWorkItem), anyString());
        verify(referencedWorkItem, never()).save();
    }

    @Test
    void testAFieldConfiguredForSeveralTypesIsRemappedOnceAndOnlyFieldsOfTheItemsTypeAreRemapped() {
        IModule targetModule = mock(IModule.class);
        IWorkItem workItem = workItemWithDescription("requirement", "");
        when(targetModule.getExternalWorkItems()).thenReturn(List.of());
        when(targetModule.getAllWorkItems()).thenReturn(List.of(workItem));
        doReturn(Text.html("a<span id=\"polarion-comment:5\"></span>b")).when(polarionService).getFieldValue(workItem, "richText");
        doNothing().when(polarionService).setFieldValue(any(), anyString(), any());
        List<DiffField> fields = List.of(
                DiffField.builder().key("richText").wiTypeId("requirement").build(),
                DiffField.builder().key("richText").wiTypeId("task").build(),
                DiffField.builder().key("richText").build(),
                DiffField.builder().key("taskOnly").wiTypeId("task").build());

        copyService.remapCommentMarkersInWorkItems(targetModule, Map.of("5", "50"), fields);

        verify(polarionService, times(1)).setFieldValue(eq(workItem), eq("richText"), any());
        verify(polarionService).setFieldValue(workItem, "richText", Text.html("a<span id=\"polarion-comment:50\"></span>b"));
        verify(polarionService, never()).getFieldValue(workItem, "taskOnly");
    }

    @Test
    void testCopyingTheCommentsGivesTheirMappingAndWritesNoWorkItem() {
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);
        IModuleComment sourceComment = mock(IModuleComment.class);
        when(sourceComment.getId()).thenReturn("5");
        when(sourceComment.getText()).thenReturn(Text.plain("comment text"));
        IPObjectList<IModuleComment> childComments = mockCommentList(List.of());
        when(sourceComment.getChildComments()).thenReturn(childComments);
        IPObjectList<IModuleComment> rootComments = mockCommentList(List.of(sourceComment));
        when(sourceModule.getRootComments(true)).thenReturn(rootComments);
        IModuleComment targetComment = mock(IModuleComment.class);
        when(targetComment.getId()).thenReturn("50");
        when(targetModule.createComment(any(Text.class))).thenReturn(targetComment);

        assertEquals(Map.of("5", "50"), copyService.copyModuleComments(sourceModule, targetModule));

        // the work items are written in the transaction of the clean-up, which saves them all
        verify(copyService, never()).remapCommentMarkersInWorkItems(any(), any(), any());
        verify(copyService, never()).restoreDescriptionCommentMarkers(any(), any(), any());
        verify(targetModule, never()).getAllWorkItems();
    }

    @Test
    void testADuplicateGetsTheCommentMarkersOfTheWorkItemAtItsPositionNotOfAnotherWithTheSameDescription() {
        // only the second of two work items with the same description has a comment, and it sits below the first one
        IWorkItem uncommented = workItemWithDescription("requirement", "Same text.");
        IWorkItem commented = workItemWithDescription("requirement", "Same<span id=\"polarion-comment:5\"></span> text.");
        IModule sourceModule = moduleWithStructure(structureNode(uncommented, false, structureNode(commented, false)));
        IWorkItem uncommentedDuplicate = workItemWithDescription("requirement", "Same text.");
        IWorkItem commentedDuplicate = workItemWithDescription("requirement", "Same text.");
        IModule targetModule = moduleWithStructure(structureNode(uncommentedDuplicate, false, structureNode(commentedDuplicate, false)));

        when(targetModule.getAllWorkItems()).thenReturn(List.of(uncommentedDuplicate, commentedDuplicate));

        List<DocumentCopyService.WorkItemCopy> workItemCopies = copyService.pairWithCopies(sourceModule, targetModule);
        copyService.restoreDescriptionCommentMarkers(targetModule, workItemCopies, Map.of("5", "50"));

        assertEquals(List.of(new DocumentCopyService.WorkItemCopy(uncommented, uncommentedDuplicate),
                new DocumentCopyService.WorkItemCopy(commented, commentedDuplicate)), workItemCopies);
        verify(commentedDuplicate).setDescription(Text.html("Same<span id=\"polarion-comment:50\"></span> text."));
        verify(commentedDuplicate).save();
        verify(uncommentedDuplicate, never()).setDescription(any());
    }

    @Test
    void testReferencedWorkItemsAreNotPaired() {
        IWorkItem origin = workItemWithDescription("requirement", "Text.");
        IWorkItem referenced = workItemWithDescription("requirement", "Referenced.");
        IModule sourceModule = moduleWithStructure(structureNode(origin, false), structureNode(referenced, true));
        IWorkItem duplicate = workItemWithDescription("requirement", "Text.");
        IModule targetModule = moduleWithStructure(structureNode(duplicate, false), structureNode(referenced, true));

        assertEquals(List.of(new DocumentCopyService.WorkItemCopy(origin, duplicate)), copyService.pairWithCopies(sourceModule, targetModule));
    }

    @Test
    void testNothingIsPairedWhenTheStructuresDifferInSize() {
        IWorkItem origin = workItemWithDescription("requirement", "Same text.");
        IModule sourceModule = moduleWithStructure(structureNode(origin, false));
        IWorkItem duplicate = workItemWithDescription("requirement", "Same text.");
        IWorkItem added = workItemWithDescription("requirement", "Same text.");
        IModule targetModule = moduleWithStructure(structureNode(duplicate, false), structureNode(added, false));

        assertTrue(copyService.pairWithCopies(sourceModule, targetModule).isEmpty());
    }

    @Test
    void testADuplicateMadeByPolarionGetsBackTheCommentMarkersOfItsOrigin() {
        // a description as Polarion stores it, and as its duplicate holds it
        String text = "Vehicle registration with unique identifiers.<br/><br/>The plate number and VIN shall be unique across the system.%s<br/>"
                + " Rationale: Duplicate records lead to wrong cost allocation.";
        IWorkItem origin = workItemWithDescription("requirement", text.formatted("<span id=\"polarion-comment:5\"></span>"));
        IWorkItem duplicate = workItemWithDescription("requirement", text.formatted(""));
        List<DocumentCopyService.WorkItemCopy> workItemCopies = List.of(new DocumentCopyService.WorkItemCopy(origin, duplicate));
        IModule targetModule = moduleHolding(duplicate);

        copyService.restoreDescriptionCommentMarkers(targetModule, workItemCopies, Map.of("5", "10"));

        verify(duplicate).setDescription(Text.html(text.formatted("<span id=\"polarion-comment:10\"></span>")));
    }

    @Test
    void testACopyWhichDiffersFromItsOriginOrIsGoneKeepsItsDescription() {
        IWorkItem changedOrigin = workItemWithDescription("requirement", "Other<span id=\"polarion-comment:6\"></span> text.");
        IWorkItem changed = workItemWithDescription("requirement", "Other text, changed.");
        IWorkItem otherTypeOrigin = workItemWithDescription("requirement", "Typed<span id=\"polarion-comment:7\"></span> text.");
        IWorkItem otherType = workItemWithDescription("task", "Typed text.");
        IWorkItem goneOrigin = workItemWithDescription("requirement", "Gone<span id=\"polarion-comment:8\"></span> text.");
        IWorkItem gone = workItemWithDescription("requirement", "Gone text.");
        IWorkItem unresolvableOrigin = workItemWithDescription("requirement", "Lost<span id=\"polarion-comment:9\"></span> text.");
        IWorkItem unresolvable = workItemWithDescription("requirement", "Lost text.");
        when(unresolvable.isUnresolvable()).thenReturn(true);
        List<DocumentCopyService.WorkItemCopy> workItemCopies = List.of(new DocumentCopyService.WorkItemCopy(changedOrigin, changed),
                new DocumentCopyService.WorkItemCopy(otherTypeOrigin, otherType), new DocumentCopyService.WorkItemCopy(goneOrigin, gone),
                new DocumentCopyService.WorkItemCopy(unresolvableOrigin, unresolvable));
        // the copy which is gone is no longer in the document
        IModule targetModule = moduleHolding(changed, otherType, unresolvable);

        copyService.restoreDescriptionCommentMarkers(targetModule, workItemCopies, Map.of("6", "60", "7", "70", "8", "80", "9", "90"));

        verify(changed, never()).setDescription(any());
        verify(otherType, never()).setDescription(any());
        verify(gone, never()).setDescription(any());
        verify(unresolvable, never()).setDescription(any());
    }

    @Test
    void testACopyIsWrittenThroughTheInstanceTheDocumentHoldsNow() {
        IWorkItem origin = workItemWithDescription("requirement", "Text<span id=\"polarion-comment:5\"></span>.");
        IWorkItem pairedCopy = workItemWithDescription("requirement", "Text.");
        // the same work item, read from the document in a later transaction
        IWorkItem currentCopy = workItemWithDescription("requirement", "Text.");
        String copyId = pairedCopy.getId();
        when(currentCopy.getId()).thenReturn(copyId);
        List<DocumentCopyService.WorkItemCopy> workItemCopies = List.of(new DocumentCopyService.WorkItemCopy(origin, pairedCopy));
        IModule targetModule = moduleHolding(currentCopy);

        copyService.restoreDescriptionCommentMarkers(targetModule, workItemCopies, Map.of("5", "50"));

        verify(currentCopy).setDescription(Text.html("Text<span id=\"polarion-comment:50\"></span>."));
        verify(currentCopy).save();
        verify(pairedCopy, never()).setDescription(any());
        verify(pairedCopy, never()).save();
    }

    @Test
    void testAReferenceWithTheSameIdFromAnotherProjectIsNotTakenForTheCopy() {
        IWorkItem origin = workItemWithDescription("requirement", "Text<span id=\"polarion-comment:5\"></span>.");
        IWorkItem copy = workItemWithDescription("requirement", "Text.");
        when(copy.getProjectId()).thenReturn("target");
        IWorkItem reference = sameIdFromOtherProject(copy);
        List<DocumentCopyService.WorkItemCopy> workItemCopies = List.of(new DocumentCopyService.WorkItemCopy(origin, copy));
        IModule targetModule = moduleHolding(reference, copy);
        when(targetModule.getExternalWorkItems()).thenReturn(List.of(reference));

        copyService.restoreDescriptionCommentMarkers(targetModule, workItemCopies, Map.of("5", "50"));

        verify(copy).setDescription(Text.html("Text<span id=\"polarion-comment:50\"></span>."));
        verify(reference, never()).setDescription(any());
    }

    @Test
    void testAWorkItemOfAnotherProjectIsNotTakenForTheCopyByItsIdAlone() {
        IWorkItem origin = workItemWithDescription("requirement", "Text<span id=\"polarion-comment:5\"></span>.");
        IWorkItem copy = workItemWithDescription("requirement", "Text.");
        when(copy.getProjectId()).thenReturn("target");
        IWorkItem otherProjects = sameIdFromOtherProject(copy);
        List<DocumentCopyService.WorkItemCopy> workItemCopies = List.of(new DocumentCopyService.WorkItemCopy(origin, copy));
        IModule targetModule = moduleHolding(otherProjects, copy);

        copyService.restoreDescriptionCommentMarkers(targetModule, workItemCopies, Map.of("5", "50"));

        verify(copy).setDescription(Text.html("Text<span id=\"polarion-comment:50\"></span>."));
        verify(otherProjects, never()).setDescription(any());
    }

    @Test
    void testDescriptionsAreRestoredAfterTheOtherFieldsAreRemapped() {
        IModule targetModule = mock(IModule.class);
        List<DiffField> fields = List.of(DiffField.builder().key("description").build());
        List<DocumentCopyService.WorkItemCopy> workItemCopies = List.of();
        Map<String, String> oldToNewCommentIdMap = Map.of("5", "50");

        copyService.copyCommentMarkersIntoWorkItems(targetModule, oldToNewCommentIdMap, fields, workItemCopies);

        InOrder order = inOrder(copyService);
        order.verify(copyService).remapCommentMarkersInWorkItems(targetModule, oldToNewCommentIdMap, fields);
        order.verify(copyService).restoreDescriptionCommentMarkers(targetModule, workItemCopies, oldToNewCommentIdMap);
    }

    @Test
    void testNoWorkItemIsTouchedWhenNoCommentsWereCopied() {
        IModule targetModule = mock(IModule.class);
        List<DiffField> fields = List.of(DiffField.builder().key("description").build());
        List<DocumentCopyService.WorkItemCopy> workItemCopies = List.of();
        Map<String, String> noComments = Map.of();

        copyService.copyCommentMarkersIntoWorkItems(targetModule, noComments, fields, workItemCopies);

        verify(copyService, never()).remapCommentMarkersInWorkItems(any(), any(), any());
        verify(copyService, never()).restoreDescriptionCommentMarkers(any(), any(), any());
    }

    private static IModule moduleWithStructure(IModule.IStructureNode... topLevelNodes) {
        IModule module = mock(IModule.class);
        IModule.IStructureNode rootNode = structureNode(null, false, topLevelNodes);
        lenient().when(module.getRootNode()).thenReturn(rootNode);
        return module;
    }

    private static IModule.IStructureNode structureNode(IWorkItem workItem, boolean external, IModule.IStructureNode... children) {
        IModule.IStructureNode node = mock(IModule.IStructureNode.class);
        lenient().when(node.getWorkItem()).thenReturn(workItem);
        lenient().when(node.isExternal()).thenReturn(external);
        lenient().when(node.getChildren()).thenReturn(List.of(children));
        return node;
    }

    private static IWorkItem sameIdFromOtherProject(IWorkItem workItem) {
        IWorkItem other = workItemWithDescription("requirement", "Text.");
        String id = workItem.getId();
        lenient().when(other.getId()).thenReturn(id);
        lenient().when(other.getProjectId()).thenReturn("other");
        return other;
    }

    private static IModule moduleHolding(IWorkItem... workItems) {
        IModule module = mock(IModule.class);
        when(module.getAllWorkItems()).thenReturn(List.of(workItems));
        return module;
    }

    private static IWorkItem workItemWithDescription(String typeId, String description) {
        IWorkItem workItem = mock(IWorkItem.class);
        lenient().when(workItem.getId()).thenReturn("WI-" + WORK_ITEM_IDS.incrementAndGet());
        ITypeOpt type = mock(ITypeOpt.class);
        lenient().when(type.getId()).thenReturn(typeId);
        lenient().when(workItem.getType()).thenReturn(type);
        lenient().when(workItem.getDescription()).thenReturn(Text.html(description));
        return workItem;
    }

    @SuppressWarnings("unchecked")
    private static IPObjectList<IModuleComment> mockCommentList(List<IModuleComment> items) {
        IPObjectList<IModuleComment> list = mock(IPObjectList.class);
        lenient().when(list.isEmpty()).thenReturn(items.isEmpty());
        lenient().when(list.iterator()).thenAnswer(invocation -> items.iterator());
        return list;
    }

    @Test
    void testCleanUpNonListFields() {

        IDataService dataService = mock(IDataService.class);
        when(trackerService.getDataService()).thenReturn(dataService);

        IPrototype workItemPrototype = mock(IPrototype.class);
        IType keyType = mock(IType.class);
        when(workItemPrototype.getKeyType(anyString())).thenReturn(keyType);
        when(dataService.getPrototype(IWorkItem.PROTO)).thenReturn(workItemPrototype);
        IPObject workItemInstance = mock(IPObject.class);
        when(dataService.createInstance(IWorkItem.PROTO)).thenReturn(workItemInstance);

        when(workItemPrototype.getKeyNames()).thenReturn(Arrays.asList("field_1", "field_2"));
        when(workItemPrototype.isKeyDefined("field_1")).thenReturn(true);
        when(workItemPrototype.isKeyRequired("field_1")).thenReturn(true);
        when(workItemPrototype.isKeyReadOnly("field_1")).thenReturn(false);
        when(workItemPrototype.isKeyDefined("field_2")).thenReturn(true);
        when(workItemPrototype.isKeyRequired("field_2")).thenReturn(false);
        when(workItemPrototype.isKeyReadOnly("field_2")).thenReturn(true);

        when(workItemInstance.getFieldLabel("field_1")).thenReturn("Field 1");
        when(workItemInstance.getFieldLabel("field_2")).thenReturn("Field 2");

        ICustomFieldsService customFieldsService = mock(ICustomFieldsService.class);
        when(dataService.getCustomFieldsService()).thenReturn(customFieldsService);

        Collection<ICustomField> customFields = new ArrayList<>();
        ICustomField customField1 = mock(ICustomField.class);
        when(customField1.getId()).thenReturn("field_3");
        when(customField1.getName()).thenReturn("Field 3");
        when(customField1.isRequired()).thenReturn(true);
        when(customField1.getDefaultValue()).thenReturn("Default 3");
        customFields.add(customField1);
        ICustomField customField2 = mock(ICustomField.class);
        when(customField2.getId()).thenReturn("field_4");
        when(customField2.getName()).thenReturn("Field 4");
        when(customField2.isRequired()).thenReturn(false);
        when(customField2.getDefaultValue()).thenReturn("Default 4");
        customFields.add(customField2);

        IContextId contextId = mock(IContextId.class);

        ITypeOpt workItemType = mock(ITypeOpt.class);
        when(workItemType.getId()).thenReturn("type");
        when(workItemType.getName()).thenReturn("Type");

        when(customFieldsService.getCustomFields(IWorkItem.PROTO, contextId, null)).thenReturn(customFields);
        when(customFieldsService.getCustomFields(IWorkItem.PROTO, contextId, workItemType.getId())).thenReturn(List.of());

        IModule module = mock(IModule.class);
        IWorkItem workItem = mock(IWorkItem.class);
        when(workItem.getType()).thenReturn(workItemType);
        when(workItem.getPrototype()).thenReturn(workItemPrototype);
        when(module.getAllWorkItems()).thenReturn(List.of(workItem));
        copyService.cleanUpFields(module, contextId, Collections.emptyList(), new NonListFieldCleaner());

        verify(workItem, never()).setValue(eq("field_1"), any());
        verify(workItem, never()).setValue(eq("field_2"), any());
        verify(workItem, times(1)).setValue("field_3", "Default 3");
        verify(workItem, times(1)).setValue("field_4", null);
    }

    @Test
    void testCleanUpListFields() {
        IDataService dataService = mock(IDataService.class);
        when(trackerService.getDataService()).thenReturn(dataService);

        ICustomFieldsService customFieldsService = mock(ICustomFieldsService.class);
        when(dataService.getCustomFieldsService()).thenReturn(customFieldsService);

        IPrototype workItemPrototype = mock(IPrototype.class);
        when(dataService.getPrototype(IWorkItem.PROTO)).thenReturn(workItemPrototype);
        IPObject workItemInstance = mock(IPObject.class);
        when(dataService.createInstance(IWorkItem.PROTO)).thenReturn(workItemInstance);

        when(workItemPrototype.getKeyNames()).thenReturn(List.of(IWorkItem.KEY_APPROVALS));
        when(workItemPrototype.isKeyDefined(IWorkItem.KEY_APPROVALS)).thenReturn(true);

        IContextId contextId = mock(IContextId.class);

        ITypeOpt workItemType = mock(ITypeOpt.class);
        when(workItemType.getId()).thenReturn("type");

        when(customFieldsService.getCustomFields(IWorkItem.PROTO, contextId, null)).thenReturn(Collections.emptyList());
        when(customFieldsService.getCustomFields(IWorkItem.PROTO, contextId, workItemType.getId())).thenReturn(Collections.emptyList());

        IModule module = mock(IModule.class);
        IWorkItem workItem = mock(IWorkItem.class);
        when(workItem.getType()).thenReturn(workItemType);
        IListType listType = mock(IListType.class);
        when(workItem.getFieldType(anyString())).thenReturn(listType);
        when(module.getAllWorkItems()).thenReturn(List.of(workItem));

        IUser user = mock(IUser.class);
        IApprovalStruct approvalStruct = mock(IApprovalStruct.class);
        when(approvalStruct.getUser()).thenReturn(user);
        when(workItem.getApprovals()).thenReturn(List.of(approvalStruct));

        copyService.cleanUpFields(module, contextId, Collections.emptyList(), new ListFieldCleaner());

        verify(workItem, times(1)).removeApprovee(user);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testCopyModuleComments_noComments() {
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);
        IPObjectList<IModuleComment> emptyComments = mock(IPObjectList.class);
        when(emptyComments.isEmpty()).thenReturn(true);
        when(sourceModule.getRootComments(true)).thenReturn(emptyComments);

        copyService.copyModuleComments(sourceModule, targetModule);

        verify(targetModule, never()).createComment(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testCopyModuleComments_rootCommentsWithMarkers() {
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        // Source has one root comment
        IModuleComment sourceComment = mock(IModuleComment.class);
        when(sourceComment.getId()).thenReturn("5");
        when(sourceComment.getText()).thenReturn(Text.plain("comment text"));
        when(sourceComment.isResolvedComment()).thenReturn(false);
        IPObjectList<IModuleComment> childComments = mock(IPObjectList.class);
        when(childComments.iterator()).thenReturn(Collections.emptyIterator());
        when(sourceComment.getChildComments()).thenReturn(childComments);

        IPObjectList<IModuleComment> rootComments = mock(IPObjectList.class);
        when(rootComments.isEmpty()).thenReturn(false);
        when(rootComments.iterator()).thenReturn(List.of(sourceComment).iterator());
        when(sourceModule.getRootComments(true)).thenReturn(rootComments);

        // Target comment created
        IModuleComment targetComment = mock(IModuleComment.class);
        when(targetComment.getId()).thenReturn("50");
        when(targetModule.createComment(any(Text.class))).thenReturn(targetComment);

        // Home page with comment markers
        when(sourceModule.getHomePageContent()).thenReturn(Text.html("page <span id=\"polarion-comment:5\"></span> content"));
        when(targetModule.getHomePageContent()).thenReturn(Text.html("page  content"));

        copyService.copyModuleComments(sourceModule, targetModule);

        verify(targetModule).createComment(Text.plain("comment text"));
        verify(targetComment, times(1)).save(); // non-resolved root is saved only once
        verify(targetComment, never()).setResolvedComment(anyBoolean());
        verify(targetModule).setHomePageContent(argThat(text ->
                text.getContent().contains("<span id=\"polarion-comment:50\"></span>")));
        verify(targetModule).save();
    }

    @Test
    @SuppressWarnings("unchecked")
    void testCopyModuleComments_resolvedComment() {
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        IModuleComment sourceComment = mock(IModuleComment.class);
        when(sourceComment.getId()).thenReturn("10");
        when(sourceComment.getText()).thenReturn(Text.plain("resolved comment"));
        when(sourceComment.isResolvedComment()).thenReturn(true);
        IPObjectList<IModuleComment> childComments = mock(IPObjectList.class);
        when(childComments.iterator()).thenReturn(Collections.emptyIterator());
        when(sourceComment.getChildComments()).thenReturn(childComments);

        IPObjectList<IModuleComment> rootComments = mock(IPObjectList.class);
        when(rootComments.isEmpty()).thenReturn(false);
        when(rootComments.iterator()).thenReturn(List.of(sourceComment).iterator());
        when(sourceModule.getRootComments(true)).thenReturn(rootComments);

        IModuleComment targetComment = mock(IModuleComment.class);
        when(targetComment.getId()).thenReturn("100");
        when(targetModule.createComment(any(Text.class))).thenReturn(targetComment);

        when(sourceModule.getHomePageContent()).thenReturn(null);

        copyService.copyModuleComments(sourceModule, targetModule);

        verify(targetComment).setResolvedComment(true);
        verify(targetComment, times(2)).save(); // first save during comment creation, second save to persist the resolved flag
    }

    @Test
    @SuppressWarnings("unchecked")
    void testCopyModuleComments_nestedChildComments() {
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        // Child comment
        IModuleComment sourceChild = mock(IModuleComment.class);
        when(sourceChild.getId()).thenReturn("20");
        when(sourceChild.getText()).thenReturn(Text.plain("child text"));
        IPObjectList<IModuleComment> grandchildren = mock(IPObjectList.class);
        when(grandchildren.iterator()).thenReturn(Collections.emptyIterator());
        when(sourceChild.getChildComments()).thenReturn(grandchildren);

        // Root comment (not resolved)
        IModuleComment sourceRoot = mock(IModuleComment.class);
        when(sourceRoot.getId()).thenReturn("10");
        when(sourceRoot.getText()).thenReturn(Text.plain("root text"));
        when(sourceRoot.isResolvedComment()).thenReturn(false);
        IPObjectList<IModuleComment> children = mock(IPObjectList.class);
        when(children.iterator()).thenReturn(List.of(sourceChild).iterator());
        when(sourceRoot.getChildComments()).thenReturn(children);

        IPObjectList<IModuleComment> rootComments = mock(IPObjectList.class);
        when(rootComments.isEmpty()).thenReturn(false);
        when(rootComments.iterator()).thenReturn(List.of(sourceRoot).iterator());
        when(sourceModule.getRootComments(true)).thenReturn(rootComments);

        IModuleComment targetRoot = mock(IModuleComment.class);
        when(targetRoot.getId()).thenReturn("100");
        when(targetModule.createComment(any(Text.class))).thenReturn(targetRoot);

        IModuleComment targetChild = mock(IModuleComment.class);
        when(targetChild.getId()).thenReturn("200");
        when(targetRoot.createChildComment(any(Text.class))).thenReturn(targetChild);

        when(sourceModule.getHomePageContent()).thenReturn(null);

        copyService.copyModuleComments(sourceModule, targetModule);

        verify(targetModule).createComment(Text.plain("root text"));
        verify(targetRoot).createChildComment(Text.plain("child text"));
        verify(targetRoot, times(1)).save(); // non-resolved root saved once
        verify(targetChild, times(1)).save();
        verify(targetRoot, never()).setResolvedComment(anyBoolean());
        verify(targetChild, never()).setResolvedComment(anyBoolean());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testCopyModuleComments_resolvedRootWithChildren() {
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        // Child comment
        IModuleComment sourceChild = mock(IModuleComment.class);
        when(sourceChild.getId()).thenReturn("20");
        when(sourceChild.getText()).thenReturn(Text.plain("child text"));
        IPObjectList<IModuleComment> grandchildren = mock(IPObjectList.class);
        when(grandchildren.iterator()).thenReturn(Collections.emptyIterator());
        when(sourceChild.getChildComments()).thenReturn(grandchildren);

        // Resolved root comment with a child
        IModuleComment sourceRoot = mock(IModuleComment.class);
        when(sourceRoot.getId()).thenReturn("10");
        when(sourceRoot.getText()).thenReturn(Text.plain("root text"));
        when(sourceRoot.isResolvedComment()).thenReturn(true);
        IPObjectList<IModuleComment> children = mock(IPObjectList.class);
        when(children.iterator()).thenReturn(List.of(sourceChild).iterator());
        when(sourceRoot.getChildComments()).thenReturn(children);

        IPObjectList<IModuleComment> rootComments = mock(IPObjectList.class);
        when(rootComments.isEmpty()).thenReturn(false);
        when(rootComments.iterator()).thenReturn(List.of(sourceRoot).iterator());
        when(sourceModule.getRootComments(true)).thenReturn(rootComments);

        IModuleComment targetRoot = mock(IModuleComment.class);
        when(targetRoot.getId()).thenReturn("100");
        when(targetModule.createComment(any(Text.class))).thenReturn(targetRoot);

        IModuleComment targetChild = mock(IModuleComment.class);
        when(targetChild.getId()).thenReturn("200");
        when(targetRoot.createChildComment(any(Text.class))).thenReturn(targetChild);

        when(sourceModule.getHomePageContent()).thenReturn(null);

        copyService.copyModuleComments(sourceModule, targetModule);

        // Resolved flag set on root after children exist
        verify(targetRoot).setResolvedComment(true);
        // Root saved twice: once after metadata, once after resolved flag
        verify(targetRoot, times(2)).save();
        // Child saved once, no resolved flag set on it (Polarion propagates from root)
        verify(targetChild, times(1)).save();
        verify(targetChild, never()).setResolvedComment(anyBoolean());
    }

}
