package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.HandleReferencesType;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DiffField;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentContentAnchor;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsContentMergePair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsContentMergeParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsFieldsMergeParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsMergeParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LinkRoleDirection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeDirection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeResult;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeWorkItemsPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.Project;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItem;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemField;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsMergeParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.FieldsDiffModel;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.LinkRole;
import ch.sbb.polarion.extension.diff_tool.settings.WorkItemsDiffSettings;
import ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource;
import ch.sbb.polarion.extension.generic.context.CurrentContextConfig;
import ch.sbb.polarion.extension.generic.context.CurrentContextExtension;
import ch.sbb.polarion.extension.generic.settings.NamedSettingsRegistry;
import ch.sbb.polarion.extension.generic.settings.SettingsService;
import ch.sbb.polarion.extension.generic.util.PObjectListStub;
import com.polarion.alm.shared.api.model.document.DocumentReference;
import com.polarion.alm.shared.api.model.document.internal.InternalDocument;
import com.polarion.alm.shared.api.model.document.internal.InternalUpdatableDocument;
import com.polarion.alm.shared.api.model.wi.WorkItemReference;
import com.polarion.alm.shared.api.transaction.RunnableInWriteTransaction;
import com.polarion.alm.shared.api.transaction.TransactionalExecutor;
import com.polarion.alm.shared.api.transaction.WriteTransaction;
import com.polarion.alm.shared.api.transaction.internal.InternalWriteTransaction;
import com.polarion.alm.shared.api.utils.collections.StrictList;
import com.polarion.alm.shared.dle.compare.DleWIsMergeAction;
import com.polarion.alm.shared.dle.compare.DleWIsMergeActionExecuter;
import com.polarion.alm.shared.dle.compare.DleWorkItemsComparator;
import com.polarion.alm.tracker.ITrackerService;
import com.polarion.alm.tracker.internal.model.HyperlinkStruct;
import com.polarion.alm.tracker.ipi.model.IInternalWorkItem;
import com.polarion.alm.tracker.internal.model.TestStep;
import com.polarion.alm.tracker.internal.model.TestSteps;
import com.polarion.alm.tracker.model.IAttachment;
import com.polarion.alm.tracker.model.IHyperlinkRoleOpt;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.IModuleAttachment;
import com.polarion.alm.tracker.model.ILinkedWorkItemStruct;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.ITestStepKeyOpt;
import com.polarion.alm.tracker.model.ITrackerProject;
import com.polarion.alm.tracker.model.ITypeOpt;
import com.polarion.alm.tracker.model.IWorkItem;
import com.polarion.core.util.types.Text;
import com.polarion.platform.persistence.IDataService;
import com.polarion.platform.persistence.WrapperException;
import com.polarion.platform.persistence.internal.CustomFieldsService;
import com.polarion.platform.persistence.model.IPObject;

import com.polarion.subterra.persistence.location.ObjectAlreadyExistsException;
import com.polarion.platform.persistence.model.IPObjectList;
import com.polarion.platform.persistence.model.IPrototype;
import com.polarion.subterra.base.data.identification.IContextId;
import com.polarion.subterra.base.data.model.CustomField;
import com.polarion.subterra.base.data.model.IEnumType;
import com.polarion.subterra.base.data.model.IListType;
import com.polarion.subterra.base.data.model.IStructType;
import com.polarion.subterra.base.data.model.IType;
import com.polarion.subterra.base.location.ILocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import static ch.sbb.polarion.extension.diff_tool.report.MergeReport.OperationResultType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

@ExtendWith({MockitoExtension.class, CurrentContextExtension.class})
@CurrentContextConfig("diff-tool")
@SuppressWarnings({"unchecked", "rawtypes"})
class MergeServiceTest {
    @Mock
    private PolarionService polarionService;
    @Mock
    private SettingsService settingsService;

    private MergeService mergeService;

    @BeforeEach
    void init() {
        mergeService = new MergeService(polarionService);
    }

    @AfterEach
    void tearDown() {
        // Unregister our mock settings
        NamedSettingsRegistry.INSTANCE.clear();
    }

    @Test
    void testMergeFailedDueToStructuralChanges() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));

        DocumentIdentifier documentIdentifier1 = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc1").revision("rev1").moduleXmlRevision("rev1").build();
        DocumentIdentifier documentIdentifier2 = DocumentIdentifier.builder().projectId("project2").spaceId("space2").name("doc2").revision("rev2").moduleXmlRevision("rev2").build();

        IModule module1 = mock(IModule.class);
        ILocation location1 = mock(ILocation.class);
        when(location1.getLocationPath()).thenReturn("space1/doc1");
        when(module1.getModuleLocation()).thenReturn(location1);
        when(polarionService.getModule(documentIdentifier1)).thenReturn(module1);

        IModule module2 = mock(IModule.class);
        ILocation location2 = mock(ILocation.class);
        when(location2.getLocationPath()).thenReturn("space2/doc2");
        when(module2.getModuleLocation()).thenReturn(location2);
        when(module2.getLastRevision()).thenReturn("rev3");
        when(polarionService.getModule(documentIdentifier2)).thenReturn(module2);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class)) {
            WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);
            DocumentsMergeParams mergeParams = new DocumentsMergeParams(documentIdentifier1, documentIdentifier2, MergeDirection.LEFT_TO_RIGHT,
                    "any", LinkRoleDirection.DIRECT, null, "any", Collections.emptyList(), false, false);
            MergeResult mergeResult = mergeService.mergeDocuments(mergeParams);
            assertFalse(mergeResult.isSuccess());
            assertTrue(mergeResult.isTargetModuleHasStructuralChanges());
        }
    }

    @Test
    void testDocumentsContentMergeFailedDueToStructuralChanges() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));

        DocumentIdentifier documentIdentifier1 = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc1").revision("rev1").moduleXmlRevision("rev1").build();
        DocumentIdentifier documentIdentifier2 = DocumentIdentifier.builder().projectId("project2").spaceId("space2").name("doc2").revision("rev2").moduleXmlRevision("rev2").build();

        IModule module1 = mock(IModule.class);
        when(polarionService.getModule(documentIdentifier1)).thenReturn(module1);

        IModule module2 = mock(IModule.class);
        when(module2.getLastRevision()).thenReturn("rev3");
        when(polarionService.getModule(documentIdentifier2)).thenReturn(module2);

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class)) {
            WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);
            DocumentsContentMergeParams mergeParams = new DocumentsContentMergeParams(documentIdentifier1, documentIdentifier2, MergeDirection.LEFT_TO_RIGHT,
                    Collections.emptyList(), false);
            MergeResult mergeResult = mergeService.mergeDocumentsContent(mergeParams);
            assertFalse(mergeResult.isSuccess());
            assertTrue(mergeResult.isTargetModuleHasStructuralChanges());
        }
    }

    @Test
    void testDocumentsFieldsMergeFailedDueToStructuralChanges() {
        IModule source = mock(IModule.class);
        IModule target = mock(IModule.class);
        when(target.getLastRevision()).thenReturn("rev3");
        when(polarionService.getModule(any())).thenReturn(source, target);

        DocumentIdentifier documentIdentifier1 = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc1").revision("rev1").moduleXmlRevision("rev1").build();
        DocumentIdentifier documentIdentifier2 = DocumentIdentifier.builder().projectId("project2").spaceId("space2").name("doc2").revision("rev2").moduleXmlRevision("rev2").build();

        MergeResult mergeResult = mergeService.mergeDocumentsFields(new DocumentsFieldsMergeParams(documentIdentifier1, documentIdentifier2,
                MergeDirection.LEFT_TO_RIGHT, List.of("a", "b", "c"), "Default"));

        assertFalse(mergeResult.isSuccess());
        assertTrue(mergeResult.isTargetModuleHasStructuralChanges());
    }

    @Test
    void testMergeFailedDueToNotAuthorized() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));

        DocumentIdentifier documentIdentifier1 = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc1").revision("rev1").moduleXmlRevision("rev1").build();
        DocumentIdentifier documentIdentifier2 = DocumentIdentifier.builder().projectId("project2").spaceId("space2").name("doc2").revision("rev2").moduleXmlRevision("rev2").build();

        IModule module1 = mock(IModule.class);
        ILocation location1 = mock(ILocation.class);
        when(location1.getLocationPath()).thenReturn("space1/doc1");
        when(module1.getModuleLocation()).thenReturn(location1);
        when(polarionService.getModule(documentIdentifier1)).thenReturn(module1);

        IModule module2 = mock(IModule.class);
        ILocation location2 = mock(ILocation.class);
        when(location2.getLocationPath()).thenReturn("space2/doc2");
        when(module2.getModuleLocation()).thenReturn(location2);
        when(module2.getLastRevision()).thenReturn("rev2");
        when(polarionService.getModule(documentIdentifier2)).thenReturn(module2);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);

        when(polarionService.userAuthorizedForMerge(any())).thenReturn(false);

        DocumentsMergeParams mergeParams = new DocumentsMergeParams(documentIdentifier1, documentIdentifier2, MergeDirection.LEFT_TO_RIGHT,
                "any", LinkRoleDirection.DIRECT, null, "any", Collections.emptyList(), false, false);

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class)) {
            WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);
            MergeResult mergeResult = mergeService.mergeDocuments(mergeParams);
            assertFalse(mergeResult.isSuccess());
            assertTrue(mergeResult.isMergeNotAuthorized());
        }
    }

    @Test
    void testDocumentsContentMergeFailedDueToChangedSource() {
        DocumentIdentifier sourceIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc1").moduleXmlRevision("rev1").build();
        DocumentIdentifier targetIdentifier = DocumentIdentifier.builder().projectId("project2").spaceId("space2").name("doc2").moduleXmlRevision("rev2").build();

        IModule sourceModule = mock(IModule.class);
        when(sourceModule.getLastRevision()).thenReturn("rev5");
        when(polarionService.getModule(sourceIdentifier)).thenReturn(sourceModule);

        IModule targetModule = mock(IModule.class);
        when(targetModule.getLastRevision()).thenReturn("rev2");
        when(polarionService.getModule(targetIdentifier)).thenReturn(targetModule);

        DocumentsContentMergePair blockPair = new DocumentsContentMergePair("WI-1", "WI-2", DocumentContentAnchor.ContentPosition.BELOW, 1);
        DocumentsContentMergeParams mergeParams = new DocumentsContentMergeParams(sourceIdentifier, targetIdentifier, MergeDirection.LEFT_TO_RIGHT,
                List.of(blockPair), false);
        MergeResult mergeResult = mergeService.mergeDocumentsContent(mergeParams);

        assertFalse(mergeResult.isSuccess());
        assertTrue(mergeResult.isSourceModuleHasStructuralChanges());
        assertFalse(mergeResult.isTargetModuleHasStructuralChanges());
        verify(polarionService, never()).userAuthorizedForMerge(any());
    }

    @Test
    void testDocumentsContentMergeOfWholeRegionIgnoresChangedSource() {
        DocumentIdentifier sourceIdentifier = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc1").moduleXmlRevision("rev1").build();
        DocumentIdentifier targetIdentifier = DocumentIdentifier.builder().projectId("project2").spaceId("space2").name("doc2").moduleXmlRevision("rev2").build();

        IModule sourceModule = mock(IModule.class);
        when(polarionService.getModule(sourceIdentifier)).thenReturn(sourceModule);

        IModule targetModule = mock(IModule.class);
        when(targetModule.getLastRevision()).thenReturn("rev2");
        when(targetModule.getProjectId()).thenReturn("project2");
        when(polarionService.getModule(targetIdentifier)).thenReturn(targetModule);

        when(polarionService.userAuthorizedForMerge("project2")).thenReturn(false);

        DocumentsContentMergePair regionPair = new DocumentsContentMergePair("WI-1", "WI-2", DocumentContentAnchor.ContentPosition.BELOW, null);
        DocumentsContentMergeParams mergeParams = new DocumentsContentMergeParams(sourceIdentifier, targetIdentifier, MergeDirection.LEFT_TO_RIGHT,
                List.of(regionPair), false);
        MergeResult mergeResult = mergeService.mergeDocumentsContent(mergeParams);

        // the merge gets past the revision checks: the source revision is not asked for
        assertFalse(mergeResult.isSourceModuleHasStructuralChanges());
        assertTrue(mergeResult.isMergeNotAuthorized());
        verify(sourceModule, never()).getLastRevision();
    }

    @Test
    void testDocumentsContentMergeFailedDueToNotAuthorized() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));

        DocumentIdentifier documentIdentifier1 = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc1").revision("rev1").moduleXmlRevision("rev1").build();
        DocumentIdentifier documentIdentifier2 = DocumentIdentifier.builder().projectId("project2").spaceId("space2").name("doc2").revision("rev2").moduleXmlRevision("rev2").build();

        IModule module1 = mock(IModule.class);
        when(polarionService.getModule(documentIdentifier1)).thenReturn(module1);

        IModule module2 = mock(IModule.class);
        when(module2.getLastRevision()).thenReturn("rev2");
        when(polarionService.getModule(documentIdentifier2)).thenReturn(module2);

        when(polarionService.userAuthorizedForMerge(any())).thenReturn(false);

        DocumentsContentMergeParams mergeParams = new DocumentsContentMergeParams(documentIdentifier1, documentIdentifier2, MergeDirection.LEFT_TO_RIGHT,
                Collections.emptyList(), false);

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class)) {
            WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);
            MergeResult mergeResult = mergeService.mergeDocumentsContent(mergeParams);
            assertFalse(mergeResult.isSuccess());
            assertTrue(mergeResult.isMergeNotAuthorized());
        }
    }

    @Test
    void testMergeDocumentsSuccess() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");

        IModule leftModule = mock(IModule.class, RETURNS_DEEP_STUBS);
        ILocation location = mock(ILocation.class);
        when(location.getLocationPath()).thenReturn("space1/doc1");
        when(leftModule.getModuleLocation()).thenReturn(location);
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        when(rightModule.getModuleLocation()).thenReturn(location);
        when(rightModule.getLastRevision()).thenReturn("rev1");
        when(rightModule.getProjectId()).thenReturn("project1");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);


        IWorkItem leftWorkItem = mock(IWorkItem.class);
        when(leftWorkItem.getId()).thenReturn("left");
        IPObjectList iPObjectList = mock(IPObjectList.class);
        when(leftWorkItem.getLinkedWorkItems()).thenReturn(iPObjectList);

        IWorkItem rightWorkItem = mock(IWorkItem.class);
        when(rightWorkItem.getId()).thenReturn("right");
        List<MergeWorkItemsPair> workItemsPairs = new ArrayList<>();

        WorkItem sourceWorkItem = WorkItem.of(leftWorkItem);
        sourceWorkItem.setLastRevision("rev1");
        WorkItem targetWorkItem = WorkItem.of(rightWorkItem);
        targetWorkItem.setLastRevision("rev1");

        MergeWorkItemsPair workItemsPair = new MergeWorkItemsPair(sourceWorkItem, targetWorkItem, List.of());
        workItemsPairs.add(workItemsPair);
        DocumentsMergeParams mergeParams = new DocumentsMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, "any", LinkRoleDirection.DIRECT, null, "any", workItemsPairs, true, false);

        when(polarionService.userAuthorizedForMerge(anyString())).thenReturn(true);

        when(mergeService.getWorkItem(workItemsPair.getLeftWorkItem())).thenReturn(leftWorkItem);
        when(mergeService.getWorkItem(workItemsPair.getRightWorkItem())).thenReturn(rightWorkItem);

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class); MockedStatic<TransactionalExecutor> transactionalExecutorMockedStatic = mockStatic(TransactionalExecutor.class)) {
            transactionalExecutorMockedStatic.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(arg -> {
                RunnableInWriteTransaction<?> runnable = arg.getArgument(0);
                runnable.run(mock(WriteTransaction.class));
                return runnable;
            });

            WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);
            ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
            when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);

            MergeService service = spy(mergeService);
            doNothing().when(service).reloadModule(rightModule);

            MergeResult result = service.mergeDocuments(mergeParams);
            assertNotNull(result);
        }
    }

    @Test
    void testDocumentsContentMergeSuccess() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");

        IModule leftModule = mock(IModule.class, RETURNS_DEEP_STUBS);
        ILocation location = mock(ILocation.class);
        when(leftModule.getModuleLocation()).thenReturn(location);
        when(leftModule.getHomePageContent()).thenReturn(Text.html("""
                <p id="polarion_1">Some text</p><div id="polarion_wiki macro name=module-workitem;params=id=left"></div>
        """));
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        when(rightModule.getHomePageContent()).thenReturn(Text.html("""
                <p id="polarion_1">Inserted paragraph</p><div id="polarion_wiki macro name=module-workitem;params=id=right"></div>
        """));
        when(rightModule.getLastRevision()).thenReturn("rev1");
        when(rightModule.getProjectId()).thenReturn("project1");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);

        List<DocumentsContentMergePair> workItemsPairs = new ArrayList<>();
        DocumentsContentMergePair workItemsPair = DocumentsContentMergePair.builder().leftWorkItemId("left").rightWorkItemId("right").contentPosition(DocumentContentAnchor.ContentPosition.ABOVE).build();
        workItemsPairs.add(workItemsPair);

        DocumentsContentMergeParams mergeParams = new DocumentsContentMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, workItemsPairs, false);

        when(polarionService.userAuthorizedForMerge(anyString())).thenReturn(true);

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class); MockedStatic<TransactionalExecutor> transactionalExecutorMockedStatic = mockStatic(TransactionalExecutor.class)) {
            transactionalExecutorMockedStatic.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(arg -> {
                RunnableInWriteTransaction<?> runnable = arg.getArgument(0);
                runnable.run(mock(WriteTransaction.class));
                return runnable;
            });

            WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);

            MergeService service = spy(mergeService);

            MergeResult result = service.mergeDocumentsContent(mergeParams);
            assertNotNull(result);
            assertTrue(result.isSuccess());
            assertEquals(1, result.getMergeReport().getModified().size());
            verify(service).copyModuleAttachments(any(), eq(rightModule), contains("Inserted paragraph"));
        }
    }

    @Test
    void testDocumentsContentMergeNothing() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");

        IModule leftModule = mock(IModule.class, RETURNS_DEEP_STUBS);
        ILocation location = mock(ILocation.class);
        when(leftModule.getModuleLocation()).thenReturn(location);
        when(leftModule.getHomePageContent()).thenReturn(Text.html("""
                <p id="polarion_1">Some text</p><div id="polarion_wiki macro name=module-workitem;params=id=left"></div>
        """));
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        when(rightModule.getHomePageContent()).thenReturn(Text.html("""
                <p id="polarion_1">Inserted paragraph</p><div id="polarion_wiki macro name=module-workitem;params=id=right"></div>
        """));
        when(rightModule.getLastRevision()).thenReturn("rev1");
        when(rightModule.getProjectId()).thenReturn("project1");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);

        DocumentsContentMergeParams mergeParams = new DocumentsContentMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, Collections.emptyList(), false);

        when(polarionService.userAuthorizedForMerge(anyString())).thenReturn(true);

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class); MockedStatic<TransactionalExecutor> transactionalExecutorMockedStatic = mockStatic(TransactionalExecutor.class)) {
            transactionalExecutorMockedStatic.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(arg -> {
                RunnableInWriteTransaction<?> runnable = arg.getArgument(0);
                runnable.run(mock(WriteTransaction.class));
                return runnable;
            });

            WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);

            MergeService service = spy(mergeService);

            MergeResult result = service.mergeDocumentsContent(mergeParams);
            assertNotNull(result);
            assertFalse(result.isSuccess());
            verify(service, never()).copyModuleAttachments(any(), any(), any());
        }
    }

    @Test
    void updateAndMoveItemAwaitModifyAndSkippedMove() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project1", "space1", "doc2", "rev1", "rev1");

        mockCustomFields();

        IModule leftModule = mock(IModule.class);
        ILocation leftLocation = mock(ILocation.class);
        when(leftLocation.getLocationPath()).thenReturn("space1/doc1");
        when(leftModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        when(rightModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(rightModule.getLastRevision()).thenReturn("rev1");
        lenient().when(rightModule.getProjectId()).thenReturn("project1");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);

        IWorkItem leftWorkItem = mock(IWorkItem.class);
        when(leftWorkItem.getId()).thenReturn("left");
        when(leftWorkItem.getProjectId()).thenReturn("project1");
        when(leftWorkItem.getLastRevision()).thenReturn("rev1");
        IPrototype prototype = mock(IPrototype.class);
        when(leftWorkItem.getPrototype()).thenReturn(prototype);

        when(leftModule.getOutlineNumberOfWorkitem(leftWorkItem)).thenReturn("1");

        IWorkItem rightWorkItem = mock(IWorkItem.class);
        when(rightWorkItem.getId()).thenReturn("right");
        when(rightWorkItem.getProjectId()).thenReturn("project1");
        when(rightWorkItem.getLastRevision()).thenReturn("rev1");

        when(rightModule.getOutlineNumberOfWorkitem(rightWorkItem)).thenReturn("1");

        IModule.IStructureNode sourceNode = mock(IModule.IStructureNode.class);
        lenient().when(leftModule.getStructureNodeOfWI(leftWorkItem)).thenReturn(sourceNode);

        IModule.IStructureNode targetNode = mock(IModule.IStructureNode.class);
        lenient().when(rightModule.getStructureNodeOfWI(rightWorkItem)).thenReturn(targetNode);

        List<MergeWorkItemsPair> workItemsPairs = new ArrayList<>();
        workItemsPairs.add(new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of()));
        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);

        List<DiffField> diffFields = new ArrayList<>();
        diffFields.add(DiffField.builder().key("title").build());

        when(workItemsDiffModel.getDiffFields()).thenReturn(diffFields);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);
        DocumentsMergeParams mergeParams = new DocumentsMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, "any", LinkRoleDirection.DIRECT, null, "any", workItemsPairs, false, false);
        DocumentsMergeContext context = new DocumentsMergeContext(polarionService, doc1, doc2, mergeParams.getMergeDirection(), mergeParams.getLinkRole(), mergeParams.getLinkRoleDirection(), workItemsDiffModel, false)
                .setAllowReferencedWorkItemMerge(mergeParams.isAllowedReferencedWorkItemMerge());

        when(polarionService.getWorkItem("project1", "left", null)).thenReturn(leftWorkItem);
        when(polarionService.getWorkItem("project1", "right", null)).thenReturn(rightWorkItem);

        MergeWorkItemsPair pair = new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of());
        pair.getLeftWorkItem().setMovedOutlineNumber("1");

        mergeService.updateAndMoveItem(pair, context);
        assertNotNull(context.getMergeReport().getEntriesByType(MODIFIED));
        assertNotNull(context.getMergeReport().getEntriesByType(MOVE_SKIPPED));
    }

    @Test
    void updateAndMoveItemAwaitModifyAndMoved() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project1", "space1", "doc2", "rev1", "rev1");

        IModule leftModule = mock(IModule.class);
        ILocation leftLocation = mock(ILocation.class);
        when(leftLocation.getLocationPath()).thenReturn("space1/doc1");
        when(leftModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        when(rightModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(rightModule.getLastRevision()).thenReturn("rev1");
        lenient().when(rightModule.getProjectId()).thenReturn("project1");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);

        IWorkItem leftWorkItem = mock(IWorkItem.class);
        when(leftWorkItem.getId()).thenReturn("left");
        when(leftWorkItem.getProjectId()).thenReturn("project1");
        when(leftWorkItem.getLastRevision()).thenReturn("rev1");

        when(leftModule.getOutlineNumberOfWorkitem(leftWorkItem)).thenReturn("2");
        lenient().when(leftModule.getAllWorkItems()).thenReturn(List.of(leftWorkItem));

        IWorkItem rightWorkItem = mock(IWorkItem.class);
        when(rightWorkItem.getId()).thenReturn("right");
        when(rightWorkItem.getProjectId()).thenReturn("project1");
        when(rightWorkItem.getLastRevision()).thenReturn("rev1");

        when(rightModule.getOutlineNumberOfWorkitem(rightWorkItem)).thenReturn("1");
        when(rightModule.getAllWorkItems()).thenReturn(List.of(rightWorkItem));

        IModule.IStructureNode sourceNode = mock(IModule.IStructureNode.class);
        lenient().when(sourceNode.getOutlineNumber()).thenReturn("1");
        lenient().when(leftModule.getStructureNodeOfWI(leftWorkItem)).thenReturn(sourceNode);
        IModule.IStructureNode parentNode = mock(IModule.IStructureNode.class);
        when(sourceNode.getParent()).thenReturn(parentNode);
        IWorkItem parentWorkItem = mock(IWorkItem.class);
        when(parentNode.getWorkItem()).thenReturn(parentWorkItem);

        IModule.IStructureNode targetNode = mock(IModule.IStructureNode.class);
        lenient().when(rightModule.getStructureNodeOfWI(rightWorkItem)).thenReturn(targetNode);
        IModule.IStructureNode parentTargetNode = mock(IModule.IStructureNode.class);
        when(targetNode.getParent()).thenReturn(parentTargetNode);
        IWorkItem targetParentWorkItem = mock(IWorkItem.class);
        when(parentTargetNode.getWorkItem()).thenReturn(targetParentWorkItem);

        List<MergeWorkItemsPair> workItemsPairs = new ArrayList<>();
        workItemsPairs.add(new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of()));
        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);
        DocumentsMergeParams mergeParams = new DocumentsMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, "any", LinkRoleDirection.DIRECT, null, "any", workItemsPairs, false, false);
        DocumentsMergeContext context = new DocumentsMergeContext(polarionService, doc1, doc2, mergeParams.getMergeDirection(), mergeParams.getLinkRole(), mergeParams.getLinkRoleDirection(), workItemsDiffModel, false)
                .setAllowReferencedWorkItemMerge(mergeParams.isAllowedReferencedWorkItemMerge());

        when(polarionService.getWorkItem("project1", "left", null)).thenReturn(leftWorkItem);
        when(polarionService.getWorkItem("project1", "right", null)).thenReturn(rightWorkItem);

        MergeWorkItemsPair pair = new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of());
        pair.getLeftWorkItem().setMovedOutlineNumber("1");

        mergeService.updateAndMoveItem(pair, context);
        assertNotNull(context.getMergeReport().getEntriesByType(MODIFIED));
    }

    @Test
    void updateAndMoveItemAwaitFixReferenced() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project1", "space1", "doc2", "rev1", "rev1");

        IModule leftModule = mock(IModule.class);
        ILocation leftLocation = mock(ILocation.class);
        when(leftLocation.getLocationPath()).thenReturn("space1/doc1");
        when(leftModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        when(rightModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(rightModule.getLastRevision()).thenReturn("rev1");
        lenient().when(rightModule.getProjectId()).thenReturn("project2");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);

        IWorkItem leftWorkItem = mock(IWorkItem.class);
        when(leftWorkItem.getId()).thenReturn("left");
        when(leftWorkItem.getProjectId()).thenReturn("project1");
        when(leftWorkItem.getLastRevision()).thenReturn("rev1");

        when(leftModule.getOutlineNumberOfWorkitem(leftWorkItem)).thenReturn("2");
        lenient().when(leftModule.getAllWorkItems()).thenReturn(List.of(leftWorkItem));

        IWorkItem rightWorkItem = mock(IWorkItem.class);
        when(rightWorkItem.getId()).thenReturn("right");
        when(rightWorkItem.getProjectId()).thenReturn("project1");
        when(rightWorkItem.getLastRevision()).thenReturn("rev1");

        when(rightModule.getOutlineNumberOfWorkitem(rightWorkItem)).thenReturn("1");
        when(rightModule.getAllWorkItems()).thenReturn(List.of(rightWorkItem));
        when(rightModule.getExternalWorkItems()).thenReturn(List.of(rightWorkItem));

        IModule.IStructureNode sourceNode = mock(IModule.IStructureNode.class);
        lenient().when(sourceNode.getOutlineNumber()).thenReturn("1");
        lenient().when(leftModule.getStructureNodeOfWI(leftWorkItem)).thenReturn(sourceNode);
        IModule.IStructureNode parentNode = mock(IModule.IStructureNode.class);
        when(sourceNode.getParent()).thenReturn(parentNode);
        IWorkItem parentWorkItem = mock(IWorkItem.class);
        when(parentNode.getWorkItem()).thenReturn(parentWorkItem);

        IModule.IStructureNode targetNode = mock(IModule.IStructureNode.class);
        lenient().when(rightModule.getStructureNodeOfWI(rightWorkItem)).thenReturn(targetNode);
        IModule.IStructureNode parentTargetNode = mock(IModule.IStructureNode.class);
        when(targetNode.getParent()).thenReturn(parentTargetNode);
        IWorkItem targetParentWorkItem = mock(IWorkItem.class);
        when(parentTargetNode.getWorkItem()).thenReturn(targetParentWorkItem);

        List<MergeWorkItemsPair> workItemsPairs = new ArrayList<>();
        workItemsPairs.add(new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of()));
        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
        ILinkRoleOpt ilinkRoleOpt = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(ilinkRoleOpt);
        DocumentsMergeParams mergeParams = new DocumentsMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, "any", LinkRoleDirection.DIRECT, null, "any", workItemsPairs, false, false);
        DocumentsMergeContext context = new DocumentsMergeContext(polarionService, doc1, doc2, mergeParams.getMergeDirection(), mergeParams.getLinkRole(), mergeParams.getLinkRoleDirection(), workItemsDiffModel, false)
                .setAllowReferencedWorkItemMerge(mergeParams.isAllowedReferencedWorkItemMerge());

        when(polarionService.getWorkItem("project1", "left", null)).thenReturn(leftWorkItem);
        when(polarionService.getWorkItem("project1", "right", null)).thenReturn(rightWorkItem);

        MergeWorkItemsPair pair = new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of());
        pair.getLeftWorkItem().setMovedOutlineNumber("1");

        MergeService service = spy(mergeService);
        doNothing().when(service).reloadModule(context.getTargetModule());

        service.updateAndMoveItem(pair, context);
        assertNotNull(context.getMergeReport().getEntriesByType(MODIFIED));
        verify(service).fixReferencedWorkItem(rightWorkItem, rightModule, context, HandleReferencesType.DEFAULT);
    }

    @Test
    void testFixReferencedWorkItem() {
        MergeService service = spy(mergeService);
        doNothing().when(service).merge(any(), any(), any(), nullable(MergeWorkItemsPair.class));
        doNothing().when(service).insertNode(any(), any(), any(), anyInt(), anyBoolean());

        IWorkItem pairedWorkItem = mock(IWorkItem.class);
        when(polarionService.getPairedWorkItems(any(), any(), any())).thenReturn(List.of(pairedWorkItem));

        IWorkItem referencedWorkItem = mock(IWorkItem.class, RETURNS_DEEP_STUBS);
        when(referencedWorkItem.getProjectId()).thenReturn("srcProjectId");

        IModule targetModule = mock(IModule.class, RETURNS_DEEP_STUBS);
        when(targetModule.getProjectId()).thenReturn("targetProjectId");
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class);

        ITrackerProject trackerProject = mock(ITrackerProject.class);
        when(polarionService.getTrackerProject("targetProjectId")).thenReturn(trackerProject);
        IWorkItem createdWorkItem = mock(IWorkItem.class);
        when(trackerProject.createWorkItem(any())).thenReturn(createdWorkItem);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);

        when(context.getLinkRole()).thenReturn("linkRoleId");
        doNothing().when(service).fixReplacedWorkItemPositionInHomePageContent(any(), nullable(String.class), nullable(String.class));
        service.fixReferencedWorkItem(referencedWorkItem, targetModule, context, HandleReferencesType.DEFAULT);
        verify(targetModule, times(1)).unreference(referencedWorkItem);
        verify(service, times(1)).insertNode(any(), any(), any(), anyInt(), eq(true));

        when(context.getLinkRole()).thenReturn("");
        service.fixReferencedWorkItem(referencedWorkItem, targetModule, context, HandleReferencesType.DEFAULT);
        verify(targetModule, times(2)).unreference(referencedWorkItem);
        verify(service, times(1)).insertNode(any(), any(), any(), anyInt(), eq(true));

        when(context.getLinkRole()).thenReturn("linkRoleId");
        service.fixReferencedWorkItem(referencedWorkItem, targetModule, context, HandleReferencesType.KEEP);
        verify(targetModule, times(3)).unreference(referencedWorkItem);
        verify(service, times(2)).insertNode(any(), any(), any(), anyInt(), eq(true));

        when(context.getLinkRole()).thenReturn("");
        service.fixReferencedWorkItem(referencedWorkItem, targetModule, context, HandleReferencesType.KEEP);
        verify(targetModule, times(3)).unreference(referencedWorkItem);
        verify(service, times(2)).insertNode(any(), any(), any(), anyInt(), eq(true));

        when(context.getLinkRole()).thenReturn("linkRoleId");
        service.fixReferencedWorkItem(referencedWorkItem, targetModule, context, HandleReferencesType.CREATE_MISSING);
        verify(targetModule, times(4)).unreference(referencedWorkItem);
        verify(service, times(0)).insertNode(any(), any(), any(), anyInt(), eq(false));
        verify(service, times(3)).insertNode(any(), any(), any(), anyInt(), eq(true));

        when(context.getLinkRole()).thenReturn("");
        service.fixReferencedWorkItem(referencedWorkItem, targetModule, context, HandleReferencesType.CREATE_MISSING);
        verify(targetModule, times(5)).unreference(referencedWorkItem);
        verify(service, times(1)).insertNode(any(), any(), any(), anyInt(), eq(false));
        verify(service, times(3)).insertNode(any(), any(), any(), anyInt(), eq(true));

        when(context.getLinkRole()).thenReturn("linkRoleId");
        service.fixReferencedWorkItem(referencedWorkItem, targetModule, context, HandleReferencesType.ALWAYS_OVERWRITE);
        verify(targetModule, times(6)).unreference(referencedWorkItem);
        verify(service, times(2)).insertNode(any(), any(), any(), anyInt(), eq(false));

        when(context.getLinkRole()).thenReturn("");
        service.fixReferencedWorkItem(referencedWorkItem, targetModule, context, HandleReferencesType.ALWAYS_OVERWRITE);
        verify(targetModule, times(7)).unreference(referencedWorkItem);
        verify(service, times(3)).insertNode(any(), any(), any(), anyInt(), eq(false));
    }

    @Test
    void testFixReplacedWorkItemPositionInHomePageContent() {
        IModule targetModule = mock(IModule.class);

        // Case 1: new item is after old item - should be moved before old item
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-1|layout=1\">OLD-1</div>" +
                "<p id=\"polarion_2\">some text</p>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-1|layout=1\">NEW-1</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-1", "NEW-1");
        verify(targetModule).setHomePageContent(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-1|layout=1\">NEW-1</div>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-1|layout=1\">OLD-1</div>" +
                "<p id=\"polarion_2\">some text</p>"));

        // Case 2: new item is before old item - should still be moved right before old item
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-2|layout=1\">NEW-2</div>" +
                "<p id=\"polarion_2\">some text</p>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-2|layout=1\">OLD-2</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-2", "NEW-2");
        verify(targetModule).setHomePageContent(Text.html(
                "<p id=\"polarion_2\">some text</p>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-2|layout=1\">NEW-2</div>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-2|layout=1\">OLD-2</div>"));

        // Case 3: new item ID ends with double quote (no extra params) - new item after old item
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-3|layout=1\">OLD-3</div>" +
                "<p id=\"polarion_2\">some text</p>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-3\">NEW-3</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-3", "NEW-3");
        verify(targetModule).setHomePageContent(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-3\">NEW-3</div>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-3|layout=1\">OLD-3</div>" +
                "<p id=\"polarion_2\">some text</p>"));

        // Case 4: new item ID ends with double quote - new item before old item
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-4\">NEW-4</div>" +
                "<p id=\"polarion_2\">some text</p>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-4|layout=1\">OLD-4</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-4", "NEW-4");
        verify(targetModule).setHomePageContent(Text.html(
                "<p id=\"polarion_2\">some text</p>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-4\">NEW-4</div>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-4|layout=1\">OLD-4</div>"));

        // Case 5: old item ID ends with double quote (no extra params)
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-5\">OLD-5</div>" +
                "<p id=\"polarion_2\">some text</p>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-5|layout=1\">NEW-5</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-5", "NEW-5");
        verify(targetModule).setHomePageContent(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-5|layout=1\">NEW-5</div>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-5\">OLD-5</div>" +
                "<p id=\"polarion_2\">some text</p>"));

        // Case 6: both items' IDs end with double quote
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-6\">OLD-6</div>" +
                "<p id=\"polarion_2\">some text</p>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-6\">NEW-6</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-6", "NEW-6");
        verify(targetModule).setHomePageContent(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-6\">NEW-6</div>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-6\">OLD-6</div>" +
                "<p id=\"polarion_2\">some text</p>"));

        // Case 7: old item not found - no change
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-7|layout=1\">NEW-7</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "MISSING-1", "NEW-7");
        verify(targetModule, never()).setHomePageContent(any());

        // Case 8: new item not found - no change
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-8|layout=1\">OLD-8</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-8", "MISSING-2");
        verify(targetModule, never()).setHomePageContent(any());

        // Case 9: old item ID is a prefix of another item's ID - should not match (OLD-9 vs OLD-99)
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-99|layout=1\">OLD-99</div>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-9|layout=1\">NEW-9</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-9", "NEW-9");
        verify(targetModule, never()).setHomePageContent(any());

        // Case 10: new item ID is a prefix of another item's ID - should not match (NEW-10 vs NEW-100)
        reset(targetModule);
        when(targetModule.getHomePageContent()).thenReturn(Text.html(
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=OLD-10|layout=1\">OLD-10</div>" +
                "<div id=\"polarion_wiki macro name=module-workitem;params=id=NEW-100|layout=1\">NEW-100</div>"));
        mergeService.fixReplacedWorkItemPositionInHomePageContent(targetModule, "OLD-10", "NEW-10");
        verify(targetModule, never()).setHomePageContent(any());
    }

    @Test
    void testMoveWorkItemOutOfDocument() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project1", "space1", "doc2", "rev1", "rev1");

        IModule leftModule = mock(IModule.class);
        ILocation leftLocation = mock(ILocation.class);
        when(leftLocation.getLocationPath()).thenReturn("space1/doc1");
        when(leftModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        when(rightModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(rightModule.getLastRevision()).thenReturn("rev1");
        lenient().when(rightModule.getProjectId()).thenReturn("project1");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);

        IWorkItem leftWorkItem = mock(IWorkItem.class);
        when(leftWorkItem.getId()).thenReturn("left");
        when(leftWorkItem.getProjectId()).thenReturn("project1");
        when(leftWorkItem.getLastRevision()).thenReturn("rev1");

        lenient().when(leftModule.getAllWorkItems()).thenReturn(List.of(leftWorkItem));

        IWorkItem rightWorkItem = mock(IWorkItem.class);
        when(rightWorkItem.getId()).thenReturn("right");
        when(rightWorkItem.getProjectId()).thenReturn("project1");
        when(rightWorkItem.getLastRevision()).thenReturn("rev1");

        MergeWorkItemsPair pair = new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of());
        pair.getLeftWorkItem().setReferenced(true);

        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);

        DocumentsMergeParams mergeParams = new DocumentsMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, "any", LinkRoleDirection.DIRECT, null, "any", List.of(pair), true, false);
        DocumentsMergeContext context = new DocumentsMergeContext(polarionService, doc1, doc2, mergeParams.getMergeDirection(), mergeParams.getLinkRole(), mergeParams.getLinkRoleDirection(), workItemsDiffModel, false)
                .setAllowReferencedWorkItemMerge(mergeParams.isAllowedReferencedWorkItemMerge());

        when(mergeService.getWorkItem(pair.getLeftWorkItem())).thenReturn(leftWorkItem);
        when(mergeService.getWorkItem(pair.getRightWorkItem())).thenReturn(rightWorkItem);

        IPObjectList iPObjectList = mock(IPObjectList.class);
        when(iPObjectList.contains(rightWorkItem)).thenReturn(true);
        when(leftWorkItem.getLinkedWorkItems()).thenReturn(iPObjectList);

        when(polarionService.getModule(doc2.getProjectId(), doc2.getSpaceId(), doc2.getName())).thenReturn(rightModule);

        boolean result = mergeService.moveWorkItemOutOfDocument(pair, context);
        assertNull(pair.getRightWorkItem());
        assertNotNull(context.getMergeReport().getEntriesByType(DETACHED));
        assertFalse(result);
    }

    @Test
    void testMergeWorkItemsSuccessfulMerge() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        WorkItemsMergeParams mergeParams = mock(WorkItemsMergeParams.class);
        Project leftProject = mock(Project.class);
        Project rightProject = mock(Project.class);
        when(mergeParams.getLeftProject()).thenReturn(leftProject);
        when(mergeParams.getRightProject()).thenReturn(rightProject);
        when(mergeParams.getMergeDirection()).thenReturn(MergeDirection.LEFT_TO_RIGHT);
        when(mergeParams.getLinkRole()).thenReturn("reuse");
        when(mergeParams.getConfigName()).thenReturn("config");
        when(mergeParams.getConfigCacheBucketId()).thenReturn("ConfigCacheBucketId");
        when(leftProject.getId()).thenReturn("projectId");
        when(rightProject.getId()).thenReturn("projectId");
        when(polarionService.userAuthorizedForMerge("projectId")).thenReturn(true);

        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class); MockedStatic<TransactionalExecutor> transactionalExecutorMockedStatic = mockStatic(TransactionalExecutor.class)) {
            WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);

            transactionalExecutorMockedStatic.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(arg -> {
                RunnableInWriteTransaction<?> runnable = arg.getArgument(0);
                runnable.run(mock(WriteTransaction.class));
                return runnable;
            });

            List<MergeWorkItemsPair> pairs = new ArrayList<>();
            MergeWorkItemsPair pair1 = mock(MergeWorkItemsPair.class);
            WorkItem leftItem1 = mock(WorkItem.class);
            WorkItem rightItem1 = mock(WorkItem.class);
            when(pair1.getLeftWorkItem()).thenReturn(leftItem1);
            when(pair1.getRightWorkItem()).thenReturn(rightItem1);

            pairs.add(pair1);
            when(mergeParams.getPairs()).thenReturn(pairs);

            ILinkRoleOpt linkRoleOpt = mock(ILinkRoleOpt.class);
            when(polarionService.getLinkRoleById(any(), any())).thenReturn(linkRoleOpt);
            IWorkItem workItem = mock(IWorkItem.class);
            when(mergeService.getWorkItem(rightItem1)).thenReturn(workItem);

            MergeResult result = mergeService.mergeWorkItems(mergeParams);

            assertNotNull(result);
            assertTrue(result.isSuccess());
            verify(polarionService).userAuthorizedForMerge("projectId");
        }
    }

    @Test
    void testMergeWorkItemsUnauthorizedUser() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
        try (MockedStatic<WorkItemsDiffModelCachedResource> mockModelCache = mockStatic(WorkItemsDiffModelCachedResource.class)) {
            mockModelCache.when(() -> WorkItemsDiffModelCachedResource.get(anyString(), anyString(), anyString())).thenReturn(workItemsDiffModel);
            WorkItemsMergeParams mergeParams = mock(WorkItemsMergeParams.class);
            Project leftProject = mock(Project.class);
            Project rightProject = mock(Project.class);
            when(mergeParams.getLeftProject()).thenReturn(leftProject);
            when(mergeParams.getRightProject()).thenReturn(rightProject);
            when(mergeParams.getMergeDirection()).thenReturn(MergeDirection.LEFT_TO_RIGHT);
            when(mergeParams.getLinkRole()).thenReturn("reuse");
            when(mergeParams.getConfigName()).thenReturn("config");
            when(mergeParams.getConfigCacheBucketId()).thenReturn("ConfigCacheBucketId");
            when(leftProject.getId()).thenReturn("projectId");
            when(rightProject.getId()).thenReturn("projectId");

            when(polarionService.userAuthorizedForMerge("projectId")).thenReturn(false);

            MergeResult result = mergeService.mergeWorkItems(mergeParams);

            assertNotNull(result);
            assertFalse(result.isSuccess());
            assertTrue(result.isMergeNotAuthorized());
            verify(polarionService).userAuthorizedForMerge("projectId");
        }
    }

    @Test
    void testUpdateItemWhenTargetHasChangedShouldReportConflict() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        WorkItemsMergeContext context = mock(WorkItemsMergeContext.class);

        WorkItem sourceWorkItem = mock(WorkItem.class);
        WorkItem targetWorkItem = mock(WorkItem.class);

        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class);

        when(context.getSourceWorkItem(pair)).thenReturn(sourceWorkItem);
        when(context.getTargetWorkItem(pair)).thenReturn(targetWorkItem);

        IWorkItem iWorkItem = mock(IWorkItem.class);
        when(iWorkItem.getLastRevision()).thenReturn("new-revision");
        when(mergeService.getWorkItem(context.getTargetWorkItem(pair))).thenReturn(iWorkItem);

        when(targetWorkItem.getLastRevision()).thenReturn("new-revision");
        when(context.getTargetWorkItem(pair).getLastRevision()).thenReturn("old-revision");

        mergeService.updateItem(pair, context, true);

        verify(context).reportEntry(eq(CONFLICTED), eq(pair), anyString());
        verify(context, never()).reportEntry(eq(MODIFIED), eq(pair), anyString());
    }

    @Test
    void testUpdateItemWhenTargetNotChanged_ShouldMergeAndReportModification() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        WorkItemsMergeContext context = new WorkItemsMergeContext(mock(Project.class), mock(Project.class), MergeDirection.LEFT_TO_RIGHT, "", LinkRoleDirection.DIRECT, mock(WorkItemsDiffModel.class), false);

        WorkItem sourceWorkItem = mock(WorkItem.class);
        WorkItem targetWorkItem = mock(WorkItem.class);

        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class);

        when(context.getSourceWorkItem(pair)).thenReturn(sourceWorkItem);
        when(context.getTargetWorkItem(pair)).thenReturn(targetWorkItem);

        IWorkItem iWorkItem = mock(IWorkItem.class);
        when(iWorkItem.getLastRevision()).thenReturn("same-revision");
        context.putTargetWorkItem(pair, iWorkItem);
        when(mergeService.getWorkItem(context.getTargetWorkItem(pair))).thenReturn(iWorkItem);

        when(targetWorkItem.getLastRevision()).thenReturn("same-revision");
        when(context.getTargetWorkItem(pair).getLastRevision()).thenReturn("same-revision");
        WorkItemsMergeContext mergeContext = spy(context);
        mergeService.updateItem(pair, context, true);
        assertNotNull(mergeContext.getMergeReport().getEntriesByType(MODIFIED));
    }

    @Test
    void testInsertWorkItemSameProject() {
        IWorkItem sourceWorkItem = mock(IWorkItem.class);
        IWorkItem destinationParentWorkItem = mock(IWorkItem.class);
        IModule targetModule = mockTargetModule();
        IModule sourceModule = mock(IModule.class);
        IModule.IStructureNode sourceNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode sourceParentNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode destinationParentNode = mock(IModule.IStructureNode.class);
        DocumentsMergeContext context = mock(DocumentsMergeContext.class);

        when(context.getSourceModule()).thenReturn(sourceModule);
        when(context.getTargetModule()).thenReturn(targetModule);

        when(sourceWorkItem.getProjectId()).thenReturn("projectA");
        when(targetModule.getProjectId()).thenReturn("projectB");

        when(polarionService.getPairedWorkItems(any(), any(), any())).thenReturn(List.of(destinationParentWorkItem));

        when(sourceModule.getStructureNodeOfWI(sourceWorkItem)).thenReturn(sourceNode);
        when(sourceNode.getParent()).thenReturn(sourceParentNode);
        when(sourceParentNode.getWorkItem()).thenReturn(sourceWorkItem);

        when(targetModule.getStructureNodeOfWI(destinationParentWorkItem)).thenReturn(destinationParentNode);

        when(sourceWorkItem.getProjectId()).thenReturn("projectB");

        IWorkItem result = mergeService.insertWorkItem(sourceWorkItem, context, true);

        assertEquals(sourceWorkItem, result);
    }

    @Test
    void testInsertWorkItemDifferentProjectWithPairedItem() {
        IWorkItem sourceWorkItem = mock(IWorkItem.class);
        IWorkItem pairedWorkItem = mock(IWorkItem.class);
        IModule targetModule = mockTargetModule();
        IModule sourceModule = mock(IModule.class);
        IModule.IStructureNode sourceNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode sourceParentNode = mock(IModule.IStructureNode.class);

        DocumentsMergeContext context = mock(DocumentsMergeContext.class);

        when(sourceModule.getStructureNodeOfWI(sourceWorkItem)).thenReturn(sourceNode);
        when(sourceNode.getParent()).thenReturn(sourceParentNode);
        when(sourceParentNode.getWorkItem()).thenReturn(sourceWorkItem);
        when(sourceParentNode.getChildren()).thenReturn(List.of(sourceNode));

        when(context.getSourceModule()).thenReturn(sourceModule);
        when(context.getTargetModule()).thenReturn(targetModule);

        when(sourceWorkItem.getProjectId()).thenReturn("projectA");
        when(targetModule.getProjectId()).thenReturn("projectB");

        when(polarionService.getPairedWorkItems(any(), any(), any()))
                .thenReturn(List.of(pairedWorkItem));

        when(sourceParentNode.getChildren()).thenReturn(List.of(sourceNode));

        when(polarionService.getPairedWorkItems(eq(sourceParentNode.getWorkItem()), eq("projectB"), any()))
                .thenReturn(List.of(pairedWorkItem));

        IWorkItem result = mergeService.insertWorkItem(sourceWorkItem, context, false);

        assertEquals(pairedWorkItem, result);
        verify(polarionService, times(2)).getPairedWorkItems(sourceWorkItem, "projectB", null);
    }

    @Test
    void testCreateReferencedWorkItemWhenTargetIsNull() {
        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class);
        IWorkItem iWorkItem = mock(IWorkItem.class);
        when(iWorkItem.getProjectId()).thenReturn("projectA");

        WorkItem source = mock(WorkItem.class);
        WorkItem target = mock(WorkItem.class);

        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        when(context.getSourceWorkItem(pair)).thenReturn(source);
        when(context.getTargetWorkItem(pair)).thenReturn(target);

        when(source.getId()).thenReturn("sourceId");

        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mockTargetModule();
        when(targetModule.getProjectId()).thenReturn("projectA");
        when(context.getTargetModule()).thenReturn(targetModule);

        IModule.IStructureNode destinationParentNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode sourceParentNode = mock(IModule.IStructureNode.class);
        when(sourceModule.getStructureNodeOfWI(iWorkItem)).thenReturn(destinationParentNode);
        when(destinationParentNode.getParent()).thenReturn(sourceParentNode);
        when(sourceParentNode.getWorkItem()).thenReturn(iWorkItem);

        when(polarionService.getPairedWorkItems(iWorkItem, "projectA", null)).thenReturn(List.of(iWorkItem));

        when(context.getSourceModule()).thenReturn(sourceModule);
        when(context.getTargetModule()).thenReturn(targetModule);

        // Ensure there is no reason to create a new work item
        when(sourceModule.getExternalWorkItems()).thenReturn(List.of(iWorkItem));

        MergeService service = spy(mergeService);
        when(service.getWorkItem(source)).thenReturn(iWorkItem);
        doNothing().when(service).reloadModule(targetModule);
        boolean result = service.createOrDeleteItem(pair, context, mock(WriteTransaction.class));
        assertTrue(result);
    }

    @Test
    void testCreateWorkItemWhenTargetIsNull() {
        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class);
        IWorkItem iWorkItem = mock(IWorkItem.class);
        when(iWorkItem.getProjectId()).thenReturn("projectA");

        WorkItem source = mock(WorkItem.class);
        WorkItem target = mock(WorkItem.class);

        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        when(context.getSourceWorkItem(pair)).thenReturn(source);
        when(context.getTargetWorkItem(pair)).thenReturn(target);

        when(source.getId()).thenReturn("sourceId");

        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mockTargetModule();

        when(targetModule.getProjectId()).thenReturn("projectA");
        when(context.getTargetModule()).thenReturn(targetModule);

        IModule.IStructureNode destinationParentNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode sourceParentNode = mock(IModule.IStructureNode.class);
        when(sourceModule.getStructureNodeOfWI(iWorkItem)).thenReturn(destinationParentNode);
        when(destinationParentNode.getParent()).thenReturn(sourceParentNode);
        when(sourceParentNode.getWorkItem()).thenReturn(iWorkItem);

        when(polarionService.getPairedWorkItems(iWorkItem, "projectA", null)).thenReturn(List.of(iWorkItem));

        when(context.getSourceModule()).thenReturn(sourceModule);
        when(context.getTargetModule()).thenReturn(targetModule);

        MergeService service = spy(mergeService);
        when(service.getWorkItem(source)).thenReturn(iWorkItem);
        doNothing().when(service).reloadModule(targetModule);

        boolean result = service.createOrDeleteItem(pair, context, mock(WriteTransaction.class));

        assertTrue(result);
        verify(context).reportEntry(eq(CREATED), eq(pair), anyString());
    }

    @Test
    void testCreateWorkItemWhenTargetIsNullAndInsertFailed() {
        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class);
        IWorkItem iWorkItem = mock(IWorkItem.class);
        when(iWorkItem.getProjectId()).thenReturn("projectA");
        when(iWorkItem.getId()).thenReturn("workItemId");

        WorkItem source = mock(WorkItem.class);
        WorkItem target = mock(WorkItem.class);

        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        when(context.getSourceWorkItem(pair)).thenReturn(source);
        when(context.getTargetWorkItem(pair)).thenReturn(target);

        when(source.getId()).thenReturn("sourceId");

        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mockTargetModule();
        when(targetModule.getProjectId()).thenReturn("projectA");
        when(context.getTargetModule()).thenReturn(targetModule);

        IModule.IStructureNode destinationParentNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode sourceParentNode = mock(IModule.IStructureNode.class);
        when(sourceModule.getStructureNodeOfWI(iWorkItem)).thenReturn(destinationParentNode);
        when(destinationParentNode.getParent()).thenReturn(sourceParentNode);
        when(sourceParentNode.getWorkItem()).thenReturn(iWorkItem);

        when(polarionService.getPairedWorkItems(iWorkItem, "projectA", null)).thenReturn(List.of(iWorkItem));

        when(context.getSourceModule()).thenReturn(sourceModule);
        when(context.getTargetModule()).thenReturn(targetModule);

        MergeService service = spy(mergeService);
        when(service.getWorkItem(source)).thenReturn(iWorkItem);
        when(service.insertWorkItem(iWorkItem, context, false)).thenReturn(null);
        doNothing().when(service).reloadModule(targetModule);
        boolean result = service.createOrDeleteItem(pair, context, mock(WriteTransaction.class));

        verify(context).reportEntry(eq(CREATION_FAILED), eq(pair), anyString());
        assertTrue(result);
    }

    @Test
    void testCopyWorkItemWhenTargetIsNull() {
        mockCustomFields();

        when(polarionService.getStandardFields()).thenReturn(List.of(
                WorkItemField.builder().key("title").build(),
                WorkItemField.builder().key("status").build(),
                WorkItemField.builder().key("priority").build()
        ));
        when(polarionService.getDeletableFields(any(), any(), any())).thenCallRealMethod();

        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class);
        when(pair.fieldSelectedForMerge(any())).thenReturn(true);
        IWorkItem iWorkItem = mock(IWorkItem.class, RETURNS_DEEP_STUBS);

        WorkItem source = mock(WorkItem.class);
        WorkItem target = mock(WorkItem.class);

        DocumentsMergeContext context = mock(DocumentsMergeContext.class, RETURNS_DEEP_STUBS);
        when(context.getLinkRoleDirection()).thenReturn(LinkRoleDirection.DIRECT);
        when(context.getSourceWorkItem(pair)).thenReturn(source);
        when(context.getTargetWorkItem(pair)).thenReturn(target);

        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
        when(workItemsDiffModel.getDiffFields()).thenReturn(List.of(
                DiffField.builder().key("title").build(),
                DiffField.builder().key("status").build()
        ));
        when(context.getWorkItemsDiffModel()).thenReturn(workItemsDiffModel);

        when(source.getId()).thenReturn("sourceId");

        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);
        when(targetModule.getProjectId()).thenReturn("projectA");
        ITrackerProject targetProjectMock = mock(ITrackerProject.class);
        IContextId contextId = mock(IContextId.class);
        when(targetProjectMock.getContextId()).thenReturn(contextId);
        when(targetModule.getProject()).thenReturn(targetProjectMock);
        when(context.getTargetModule()).thenReturn(targetModule);

        when(polarionService.getPairedWorkItems(iWorkItem, "projectA", null)).thenReturn(List.of());

        when(context.getSourceModule()).thenReturn(sourceModule);
        when(context.getTargetModule()).thenReturn(targetModule);

        Text text = mock(Text.class);
        when(text.getContent()).thenReturn("""
                <html>
                    <h3 id="123">Test</h3>
                    <p>Test text</p>
                    <div id="456">test</div>
                    <p>Test Text</p>
                </html>/>
                """);
        when(context.getSourceModule().getHomePageContent()).thenReturn(text);
        when(context.getTargetModule().getHomePageContent()).thenReturn(text);

        when(sourceModule.getExternalWorkItems()).thenReturn(List.of());

        MergeService service = spy(mergeService);
        when(service.getWorkItem(source)).thenReturn(iWorkItem);
        doNothing().when(service).reloadModule(targetModule);

        InternalWriteTransaction internalWriteTransaction = mock(InternalWriteTransaction.class);
        InternalUpdatableDocument internalUpdatableDocument = mock(InternalUpdatableDocument.class);
        DocumentReference documentReference = mock(DocumentReference.class);
        when(internalUpdatableDocument.getReferenceToCurrent()).thenReturn(documentReference);
        when(documentReference.projectId()).thenReturn("projectA");

        DleWIsMergeActionExecuter dleWIsMergeActionExecuter = new DleWIsMergeActionExecuter(internalUpdatableDocument, mock(StrictList.class), mock(StrictList.class));
        WorkItemReference createdWorkItemReference = mock(WorkItemReference.class);
        when(createdWorkItemReference.projectId()).thenReturn("projectA");
        when(createdWorkItemReference.id()).thenReturn("id");
        dleWIsMergeActionExecuter.workItemsCreatedByDuplicateAction.add(createdWorkItemReference);
        doReturn(dleWIsMergeActionExecuter).when(service).getDleWIsMergeActionExecuter(any(), eq(internalWriteTransaction), eq(context));

        IListType iListType = mock(IListType.class, RETURNS_DEEP_STUBS);
        when(iWorkItem.getPrototype().getKeyType("linkedWorkItems")).thenReturn(iListType);
        IStructType istructType = mock(IStructType.class, RETURNS_DEEP_STUBS);
        when(iListType.getItemType()).thenReturn(istructType);
        IEnumType iEnumType = mock(IEnumType.class);
        when(iEnumType.getEnumerationId()).thenReturn("roleEnumId");
        when(istructType.getKeyType("role")).thenReturn(iEnumType);

        IInternalWorkItem createdWorkItem = mock(IInternalWorkItem.class);
        when(createdWorkItem.isHeading()).thenReturn(true);
        lenient().when(polarionService.getWorkItem("projectA", "id")).thenReturn(createdWorkItem);

        boolean result = service.createOrDeleteItem(pair, context, internalWriteTransaction);
        assertTrue(result);
        verify(createdWorkItem).addLinkedItem(eq(iWorkItem), any(), isNull(), eq(false));
        verify(iWorkItem, never()).addLinkedItem(eq(createdWorkItem), any(), any(), anyBoolean());
    }

    @Test
    void testCopyWorkItemWhenTargetIsNullReverseLinkDirection() {
        mockCustomFields();

        when(polarionService.getStandardFields()).thenReturn(List.of(
                WorkItemField.builder().key("title").build(),
                WorkItemField.builder().key("status").build(),
                WorkItemField.builder().key("priority").build()
        ));
        when(polarionService.getDeletableFields(any(), any(), any())).thenCallRealMethod();

        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class);
        when(pair.fieldSelectedForMerge(any())).thenReturn(true);
        IWorkItem iWorkItem = mock(IWorkItem.class, RETURNS_DEEP_STUBS);

        WorkItem source = mock(WorkItem.class);
        WorkItem target = mock(WorkItem.class);

        DocumentsMergeContext context = mock(DocumentsMergeContext.class, RETURNS_DEEP_STUBS);
        when(context.getLinkRoleDirection()).thenReturn(LinkRoleDirection.REVERSE);
        when(context.getSourceWorkItem(pair)).thenReturn(source);
        when(context.getTargetWorkItem(pair)).thenReturn(target);

        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
        when(workItemsDiffModel.getDiffFields()).thenReturn(List.of(
                DiffField.builder().key("title").build(),
                DiffField.builder().key("status").build()
        ));
        when(context.getWorkItemsDiffModel()).thenReturn(workItemsDiffModel);

        when(source.getId()).thenReturn("sourceId");

        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);
        when(targetModule.getProjectId()).thenReturn("projectA");
        ITrackerProject targetProjectMock = mock(ITrackerProject.class);
        IContextId contextId = mock(IContextId.class);
        when(targetProjectMock.getContextId()).thenReturn(contextId);
        when(targetModule.getProject()).thenReturn(targetProjectMock);
        when(context.getTargetModule()).thenReturn(targetModule);

        when(polarionService.getPairedWorkItems(iWorkItem, "projectA", null)).thenReturn(List.of());

        when(context.getSourceModule()).thenReturn(sourceModule);
        when(context.getTargetModule()).thenReturn(targetModule);

        Text text = mock(Text.class);
        when(text.getContent()).thenReturn("""
                <html>
                    <h3 id="123">Test</h3>
                    <p>Test text</p>
                    <div id="456">test</div>
                    <p>Test Text</p>
                </html>/>
                """);
        when(context.getSourceModule().getHomePageContent()).thenReturn(text);
        when(context.getTargetModule().getHomePageContent()).thenReturn(text);

        when(sourceModule.getExternalWorkItems()).thenReturn(List.of());

        MergeService service = spy(mergeService);
        when(service.getWorkItem(source)).thenReturn(iWorkItem);
        doNothing().when(service).reloadModule(targetModule);

        InternalWriteTransaction internalWriteTransaction = mock(InternalWriteTransaction.class);
        InternalUpdatableDocument internalUpdatableDocument = mock(InternalUpdatableDocument.class);
        DocumentReference documentReference = mock(DocumentReference.class);
        when(internalUpdatableDocument.getReferenceToCurrent()).thenReturn(documentReference);
        when(documentReference.projectId()).thenReturn("projectA");

        DleWIsMergeActionExecuter dleWIsMergeActionExecuter = new DleWIsMergeActionExecuter(internalUpdatableDocument, mock(StrictList.class), mock(StrictList.class));
        WorkItemReference createdWorkItemReference = mock(WorkItemReference.class);
        when(createdWorkItemReference.projectId()).thenReturn("projectA");
        when(createdWorkItemReference.id()).thenReturn("id");
        dleWIsMergeActionExecuter.workItemsCreatedByDuplicateAction.add(createdWorkItemReference);
        doReturn(dleWIsMergeActionExecuter).when(service).getDleWIsMergeActionExecuter(any(), eq(internalWriteTransaction), eq(context));

        IListType iListType = mock(IListType.class, RETURNS_DEEP_STUBS);
        when(iWorkItem.getPrototype().getKeyType("linkedWorkItems")).thenReturn(iListType);
        IStructType istructType = mock(IStructType.class, RETURNS_DEEP_STUBS);
        when(iListType.getItemType()).thenReturn(istructType);
        IEnumType iEnumType = mock(IEnumType.class);
        when(iEnumType.getEnumerationId()).thenReturn("roleEnumId");
        when(istructType.getKeyType("role")).thenReturn(iEnumType);

        IInternalWorkItem createdWorkItem = mock(IInternalWorkItem.class);
        when(createdWorkItem.isHeading()).thenReturn(true);
        lenient().when(polarionService.getWorkItem("projectA", "id")).thenReturn(createdWorkItem);

        boolean result = service.createOrDeleteItem(pair, context, internalWriteTransaction);
        assertTrue(result);
        verify(iWorkItem).addLinkedItem(eq(createdWorkItem), any(), isNull(), eq(false));
        verify(iWorkItem).save();
        verify(createdWorkItem, never()).addLinkedItem(eq(iWorkItem), any(), any(), anyBoolean());
    }

    @Test
    void testDeleteWorkItemWhenSourceIsNull() {
        WorkItem source = null;
        WorkItem target = mock(WorkItem.class);
        IWorkItem targetWorkItem = mock(IWorkItem.class);
        MergeService service = spy(mergeService);
        when(service.getWorkItem(null)).thenReturn(null);
        when(service.getWorkItem(target)).thenReturn(targetWorkItem);
        when(targetWorkItem.getId()).thenReturn("targetID");

        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class);
        when(pair.getLeftWorkItem()).thenReturn(source);
        when(pair.getRightWorkItem()).thenReturn(target);

        DocumentIdentifier leftIdentifier = mock(DocumentIdentifier.class);
        when(leftIdentifier.getProjectId()).thenReturn("projectA");
        DocumentIdentifier rightIdentifier = mock(DocumentIdentifier.class);
        when(rightIdentifier.getProjectId()).thenReturn("projectA");

        IModule leftModule = mock(IModule.class);
        ILocation leftLocation = mock(ILocation.class);
        when(leftLocation.getLocationPath()).thenReturn("test/leftLocation");
        when(leftModule.getModuleLocation()).thenReturn(leftLocation);

        IModule rightModule = mock(IModule.class);
        when(rightModule.getModuleLocation()).thenReturn(leftLocation);

        when(polarionService.getModule(leftIdentifier)).thenReturn(leftModule);
        when(polarionService.getModule(rightIdentifier)).thenReturn(rightModule);

        WorkItemsDiffModel model = mock(WorkItemsDiffModel.class);
        ILinkRoleOpt iLinkRoleOpt = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(eq("someLinkRole"), any())).thenReturn(iLinkRoleOpt);
        DocumentsMergeContext context = new DocumentsMergeContext(polarionService, leftIdentifier, rightIdentifier, MergeDirection.LEFT_TO_RIGHT, "someLinkRole", LinkRoleDirection.DIRECT, model, false)
                .setAllowReferencedWorkItemMerge(true);
        IWorkItem workItem = mock(IWorkItem.class);
        lenient().when(mergeService.getWorkItem(target)).thenReturn(workItem);

        when(polarionService.getModule("projectA", null, null)).thenReturn(rightModule);
        doNothing().when(service).reloadModule(any());
        boolean result = service.createOrDeleteItem(pair, context, mock(WriteTransaction.class));

        assertTrue(result);
        verify(service).deleteWorkItemFromDocument(context.getTargetDocumentIdentifier(), targetWorkItem);
        assertFalse(context.getMergeReport().getEntriesByType(DELETED).isEmpty());
        verify(service).reloadModule(context.getTargetModule());
    }

    @Test
    void testCreateItemSuccess() {
        WorkItemsMergeContext context = mock(WorkItemsMergeContext.class);
        WorkItemsPair pair = mock(WorkItemsPair.class);
        IWorkItem sourceWorkItem = mock(IWorkItem.class);
        IWorkItem newWorkItem = mock(IWorkItem.class);

        WorkItem workItem = mock(WorkItem.class);

        when(context.getLinkRoleDirection()).thenReturn(LinkRoleDirection.DIRECT);
        when(context.getSourceWorkItem(pair)).thenReturn(workItem);
        when(context.getTargetWorkItem(pair)).thenReturn(null);
        when(mergeService.getWorkItem(workItem)).thenReturn(sourceWorkItem);
        ITypeOpt type = mock(ITypeOpt.class);
        when(sourceWorkItem.getType()).thenReturn(type);
        when(sourceWorkItem.getType().getId()).thenReturn("defect");
        Project targetProject = mock(Project.class);
        when(context.getTargetProject()).thenReturn(targetProject);
        when(context.getTargetProject().getId()).thenReturn("targetProjectId");
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        when(polarionService.getTrackerProject("targetProjectId")).thenReturn(trackerProject);
        when(trackerProject.createWorkItem("defect")).thenReturn(newWorkItem);
        when(newWorkItem.getId()).thenReturn("newItemId");
        when(sourceWorkItem.getId()).thenReturn("sourceItemId");

        ILinkRoleOpt iLinkRoleOpt = mock(ILinkRoleOpt.class);
        IWorkItem result = mergeService.createItem(pair, iLinkRoleOpt, context);

        assertNotNull(result);
        verify(newWorkItem).addLinkedItem(sourceWorkItem, iLinkRoleOpt, null, false);
        verify(newWorkItem).save();
        verify(sourceWorkItem, never()).addLinkedItem(any(), any(), any(), anyBoolean());
    }

    @Test
    void testCreateItemReverseDirection() {
        WorkItemsMergeContext context = mock(WorkItemsMergeContext.class);
        WorkItemsPair pair = mock(WorkItemsPair.class);
        IWorkItem sourceWorkItem = mock(IWorkItem.class);
        IWorkItem newWorkItem = mock(IWorkItem.class);

        WorkItem workItem = mock(WorkItem.class);

        when(context.getLinkRoleDirection()).thenReturn(LinkRoleDirection.REVERSE);
        when(context.getSourceWorkItem(pair)).thenReturn(workItem);
        when(context.getTargetWorkItem(pair)).thenReturn(null);
        when(mergeService.getWorkItem(workItem)).thenReturn(sourceWorkItem);
        ITypeOpt type = mock(ITypeOpt.class);
        when(sourceWorkItem.getType()).thenReturn(type);
        when(sourceWorkItem.getType().getId()).thenReturn("defect");
        Project targetProject = mock(Project.class);
        when(context.getTargetProject()).thenReturn(targetProject);
        when(context.getTargetProject().getId()).thenReturn("targetProjectId");
        ITrackerProject trackerProject = mock(ITrackerProject.class);
        when(polarionService.getTrackerProject("targetProjectId")).thenReturn(trackerProject);
        when(trackerProject.createWorkItem("defect")).thenReturn(newWorkItem);
        when(newWorkItem.getId()).thenReturn("newItemId");
        when(sourceWorkItem.getId()).thenReturn("sourceItemId");

        ILinkRoleOpt iLinkRoleOpt = mock(ILinkRoleOpt.class);
        IWorkItem result = mergeService.createItem(pair, iLinkRoleOpt, context);

        assertNotNull(result);
        verify(newWorkItem).save();
        verify(newWorkItem, never()).addLinkedItem(any(), any(), any(), anyBoolean());
        verify(sourceWorkItem).addLinkedItem(newWorkItem, iLinkRoleOpt, null, false);
        verify(sourceWorkItem).save();
    }

    @Test
    void testDeleteItemSuccess() {
        WorkItemsMergeContext context = mock(WorkItemsMergeContext.class);
        WorkItemsPair pair = mock(WorkItemsPair.class);
        WorkItem targetWorkItem = mock(WorkItem.class);
        when(context.getSourceWorkItem(pair)).thenReturn(null);
        when(context.getTargetWorkItem(pair)).thenReturn(targetWorkItem);

        IWorkItem target = mock(IWorkItem.class);
        when(mergeService.getWorkItem(context.getTargetWorkItem(pair))).thenReturn(target);
        doNothing().when(target).delete();

        boolean result = mergeService.deleteItem(pair, context);

        assertTrue(result);
    }

    @Test
    void testMergeDocumentsFieldsSuccessful() {
        IModule source = mock(IModule.class);
        IModule target = mock(IModule.class);
        when(polarionService.getModule(any())).thenReturn(source, target);
        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("a", "b", "c")).build();
        when(polarionService.getFieldsDiffModel(any(), eq("Default"))).thenReturn(model);

        when(polarionService.userAuthorizedForMerge(any())).thenReturn(false);
        MergeResult mergeResult = mergeService.mergeDocumentsFields(new DocumentsFieldsMergeParams(mock(DocumentIdentifier.class), mock(DocumentIdentifier.class),
                MergeDirection.LEFT_TO_RIGHT, List.of("a", "b", "c"), "Default"));
        assertFalse(mergeResult.isSuccess());
        assertTrue(mergeResult.isMergeNotAuthorized());
        try (MockedStatic<TransactionalExecutor> transactionalExecutorMockedStatic = mockStatic(TransactionalExecutor.class)) {
            transactionalExecutorMockedStatic.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(arg -> {
                RunnableInWriteTransaction<?> runnable = arg.getArgument(0);
                runnable.run(mock(WriteTransaction.class));
                return runnable;
            });
            when(polarionService.userAuthorizedForMerge(any())).thenReturn(true);

            mergeResult = mergeService.mergeDocumentsFields(new DocumentsFieldsMergeParams(mock(DocumentIdentifier.class), mock(DocumentIdentifier.class),
                    MergeDirection.LEFT_TO_RIGHT, List.of("a", "b", "c"), "Default"));
            assertTrue(mergeResult.isSuccess());
            assertEquals(3, mergeResult.getMergeReport().getCopied().size());
        }
    }

    @Test
    void testMergeDocumentsFieldsUnsuccessful() {
        IModule source = mock(IModule.class);
        IModule target = mock(IModule.class);
        doThrow(IllegalArgumentException.class).when(target).setValue(anyString(), any());

        when(polarionService.getModule(any())).thenReturn(source, target);
        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("a", "b")).build();
        when(polarionService.getFieldsDiffModel(any(), eq("Default"))).thenReturn(model);

        when(polarionService.userAuthorizedForMerge(any())).thenReturn(false);
        MergeResult mergeResult = mergeService.mergeDocumentsFields(new DocumentsFieldsMergeParams(mock(DocumentIdentifier.class), mock(DocumentIdentifier.class),
                MergeDirection.LEFT_TO_RIGHT, List.of("a", "b"), "Default"));
        assertFalse(mergeResult.isSuccess());
        assertTrue(mergeResult.isMergeNotAuthorized());
        try (MockedStatic<TransactionalExecutor> transactionalExecutorMockedStatic = mockStatic(TransactionalExecutor.class)) {
            transactionalExecutorMockedStatic.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(arg -> {
                RunnableInWriteTransaction<?> runnable = arg.getArgument(0);
                runnable.run(mock(WriteTransaction.class));
                return runnable;
            });
            when(polarionService.userAuthorizedForMerge(any())).thenReturn(true);

            mergeResult = mergeService.mergeDocumentsFields(new DocumentsFieldsMergeParams(mock(DocumentIdentifier.class), mock(DocumentIdentifier.class),
                    MergeDirection.LEFT_TO_RIGHT, List.of("a", "b"), "Default"));
            assertFalse(mergeResult.isSuccess());
            assertEquals(2, mergeResult.getMergeReport().getWarnings().size());
        }
    }

    @Test
    void testMergeDocumentsFieldsSkipsFieldsNotInConfiguration() {
        IModule source = mock(IModule.class);
        IModule target = mock(IModule.class);
        when(polarionService.getModule(any())).thenReturn(source, target);
        when(polarionService.userAuthorizedForMerge(any())).thenReturn(true);

        DocumentIdentifier left = DocumentIdentifier.builder().projectId("project1").spaceId("space1").name("doc1").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("project2").spaceId("space2").name("doc2").build();
        FieldsDiffModel model = FieldsDiffModel.builder().diffFields(List.of("a")).build();
        when(polarionService.getFieldsDiffModel("project1", "Specs")).thenReturn(model);
        when(source.getValue("a")).thenReturn("value");
        DocumentsFieldsMergeParams mergeParams = new DocumentsFieldsMergeParams(left, right, MergeDirection.LEFT_TO_RIGHT, List.of("a", "b"), "Specs");

        try (MockedStatic<TransactionalExecutor> transactionalExecutorMockedStatic = mockStatic(TransactionalExecutor.class)) {
            WriteTransaction transaction = mock(WriteTransaction.class);
            transactionalExecutorMockedStatic.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(arg -> {
                RunnableInWriteTransaction<?> runnable = arg.getArgument(0);
                runnable.run(transaction);
                return runnable;
            });

            MergeResult mergeResult = mergeService.mergeDocumentsFields(mergeParams);

            assertTrue(mergeResult.isSuccess());
            assertEquals(1, mergeResult.getMergeReport().getCopied().size());
            assertEquals(1, mergeResult.getMergeReport().getWarnings().size());
            verify(target).setValue("a", "value");
            verify(target, never()).setValue(eq("b"), any());
        }
    }

    @Test
    void testMoveWhenTargetDestinationNodeExists() {
        IModule.IStructureNode sourceNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode targetNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode targetDestinationParentNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode targetDestinationNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode parent = mock(IModule.IStructureNode.class, RETURNS_DEEP_STUBS);
        DocumentsMergeContext mergeContext = mock(DocumentsMergeContext.class);
        IModule targetModule = mock(IModule.class);
        IWorkItem targetWorkItem = mock(IWorkItem.class);
        when(targetModule.getAllWorkItems()).thenReturn(List.of(targetWorkItem));
        when(targetModule.getOutlineNumberOfWorkitem(targetWorkItem)).thenReturn("1");

        when(mergeContext.getTargetModule()).thenReturn(targetModule);

        List<IModule.IStructureNode> children = new ArrayList<>();
        children.add(targetNode);
        children.add(mock(IModule.IStructureNode.class));
        when(parent.getChildren()).thenReturn(children);
        when(targetDestinationNode.getParent()).thenReturn(parent);

        MergeService service = spy(mergeService);
        when(service.getTargetDestinationNumber(sourceNode, targetDestinationParentNode)).thenReturn("1");
        when(service.getNodeByOutlineNumber(targetModule, "1")).thenReturn(targetDestinationNode);


        boolean result = service.move(sourceNode, targetNode, targetDestinationParentNode, mergeContext);

        assertTrue(result);
        verify(parent, times(1)).addChild(any(), anyInt());
    }

    @Test
    void testMoveWhenTargetDestinationNodeDoesNotExist() {
        IModule.IStructureNode sourceNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode targetNode = mock(IModule.IStructureNode.class);

        IModule.IStructureNode targetDestinationParentNode = mock(IModule.IStructureNode.class);

        IModule.IStructureNode parent = mock(IModule.IStructureNode.class, RETURNS_DEEP_STUBS);
        DocumentsMergeContext mergeContext = mock(DocumentsMergeContext.class);
        IModule targetModule = mock(IModule.class);
        IWorkItem targetWorkItem = mock(IWorkItem.class);
        when(targetModule.getAllWorkItems()).thenReturn(List.of(targetWorkItem));
        when(targetModule.getOutlineNumberOfWorkitem(targetWorkItem)).thenReturn("1");

        when(mergeContext.getTargetModule()).thenReturn(targetModule);

        List<IModule.IStructureNode> children = new ArrayList<>();
        children.add(targetNode);
        children.add(mock(IModule.IStructureNode.class));
        when(parent.getChildren()).thenReturn(children);

        MergeService service = spy(mergeService);
        when(service.getTargetDestinationNumber(sourceNode, targetDestinationParentNode)).thenReturn("1");
        when(service.getNodeByOutlineNumber(targetModule, "1")).thenReturn(null);


        boolean result = service.move(sourceNode, targetNode, targetDestinationParentNode, mergeContext);

        assertTrue(result);
        verify(targetDestinationParentNode, times(1)).moveNodeAsLastChild(targetNode);
    }

    @Test
    void testAllNodesOfAnOutlineNumberAreFound() {
        // Polarion can give one outline number to several work items of a document
        IModule module = mock(IModule.class);
        IWorkItem requirement = mock(IWorkItem.class);
        IWorkItem heading = mock(IWorkItem.class);
        IWorkItem other = mock(IWorkItem.class);
        IModule.IStructureNode requirementNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode headingNode = mock(IModule.IStructureNode.class);
        when(module.getAllWorkItems()).thenReturn(List.of(requirement, heading, other));
        when(module.getOutlineNumberOfWorkitem(requirement)).thenReturn("2");
        when(module.getOutlineNumberOfWorkitem(heading)).thenReturn("2");
        when(module.getOutlineNumberOfWorkitem(other)).thenReturn("3");
        when(module.getStructureNodeOfWI(requirement)).thenReturn(requirementNode);
        when(module.getStructureNodeOfWI(heading)).thenReturn(headingNode);

        assertEquals(List.of(requirementNode, headingNode), mergeService.getNodesByOutlineNumber(module, "2"));
        assertEquals(List.of(), mergeService.getNodesByOutlineNumber(module, "4"));
    }

    @Test
    void testRoleNotFound() {
        PolarionService polarionServiceMock = mock(PolarionService.class);

        DocumentIdentifier leftIdentifier = mock(DocumentIdentifier.class);
        DocumentIdentifier rightIdentifier = mock(DocumentIdentifier.class);

        IModule leftModule = mock(IModule.class);
        IModule rightModule = mock(IModule.class);
        when(polarionServiceMock.getModule(leftIdentifier)).thenReturn(leftModule);
        when(polarionServiceMock.getModule(rightIdentifier)).thenReturn(rightModule);

        WorkItemsDiffModel model = mock(WorkItemsDiffModel.class);
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                new DocumentsMergeContext(polarionServiceMock, leftIdentifier, rightIdentifier, MergeDirection.LEFT_TO_RIGHT, "someLinkRole", LinkRoleDirection.DIRECT, model, false));
        assertEquals("No link role could be found by ID 'someLinkRole'", exception.getMessage());
    }

    @Test
    void testGetDleWIsMergeActionExecuter() {
        IWorkItem sourceWorkItem = mock(IWorkItem.class);
        InternalWriteTransaction transaction = mock(InternalWriteTransaction.class);
        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        InternalDocument leftDocument = mock(InternalDocument.class);
        InternalDocument rightDocument = mock(InternalDocument.class);
        DleWorkItemsComparator comparator = mock(DleWorkItemsComparator.class);
        InternalUpdatableDocument targetDocument = mock(InternalUpdatableDocument.class);
        DleWIsMergeAction action = mock(DleWIsMergeAction.class);

        DocumentReference mockSourceDocumentReference = mock(DocumentReference.class);
        DocumentReference mockTargetDocumentReference = mock(DocumentReference.class);

        when(targetDocument.getReferenceToCurrent()).thenReturn(mockTargetDocumentReference);

        when(context.getSourceDocumentReference()).thenReturn(mockSourceDocumentReference);
        when(context.getTargetDocumentReference()).thenReturn(mockTargetDocumentReference);

        when(mockSourceDocumentReference.get(transaction)).thenReturn(leftDocument);
        when(mockTargetDocumentReference.get(transaction)).thenReturn(rightDocument);

        MergeService service = spy(mergeService);

        doReturn(comparator).when(service).createComparator(transaction, leftDocument, rightDocument);

        when(context.getTargetDocumentReference().getUpdatable(transaction)).thenReturn(targetDocument);
        @SuppressWarnings("unchecked") StrictList<String> leftPartsOrder = mock(StrictList.class);
        when(comparator.getLeftMergedPartsOrder()).thenReturn(leftPartsOrder);
        @SuppressWarnings("unchecked") StrictList<String> rightPartsOrder = mock(StrictList.class);
        when(comparator.getRightMergedPartsOrder()).thenReturn(rightPartsOrder);
        when(sourceWorkItem.getProjectId()).thenReturn("projectId");
        when(sourceWorkItem.getId()).thenReturn("workItemId");
        when(sourceWorkItem.getRevision()).thenReturn("revision");
        when(service.getAction(sourceWorkItem)).thenReturn(action);
        doReturn(mock(Consumer.class)).when(action).execute(any());

        DleWIsMergeActionExecuter result = service.getDleWIsMergeActionExecuter(sourceWorkItem, transaction, context);

        assertNotNull(result);
        assertInstanceOf(DleWIsMergeActionExecuter.class, result);
    }

    @Test
    void testRemoveWrongHyperlinks() {
        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);
        when(context.getWorkItemsDiffModel()).thenReturn(workItemsDiffModel);
        IWorkItem workItem = mock(IWorkItem.class);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        HyperlinkStruct allowedLink = mock(HyperlinkStruct.class);
        IHyperlinkRoleOpt iHyperlinkRoleOpt = mock(IHyperlinkRoleOpt.class);
        when(iHyperlinkRoleOpt.getId()).thenReturn("role");
        when(allowedLink.getRole()).thenReturn(iHyperlinkRoleOpt);

        HyperlinkStruct forbiddenLink = mock(HyperlinkStruct.class);
        IHyperlinkRoleOpt forbiddenHyperlinkRoleOpt = mock(IHyperlinkRoleOpt.class);
        when(forbiddenHyperlinkRoleOpt.getId()).thenReturn("forbiddenHyperlinkRole");
        when(forbiddenLink.getRole()).thenReturn(forbiddenHyperlinkRoleOpt);

        HyperlinkStruct wrongConfigLink = mock(HyperlinkStruct.class);
        IHyperlinkRoleOpt wrongHyperlinkRoleOpt = mock(IHyperlinkRoleOpt.class);
        when(wrongHyperlinkRoleOpt.getId()).thenReturn("wrongHyperlinkRole");
        when(wrongConfigLink.getRole()).thenReturn(wrongHyperlinkRoleOpt);

        List<Object> hyperlinks = new ArrayList<>();
        hyperlinks.add(allowedLink);
        hyperlinks.add(forbiddenLink);
        hyperlinks.add(wrongConfigLink);

        when(workItem.getHyperlinks()).thenReturn(hyperlinks);
        ITypeOpt typeOpt = mock(ITypeOpt.class);
        when(typeOpt.getId()).thenReturn("type");
        when(workItem.getType()).thenReturn(typeOpt);

        when(workItem.getProjectId()).thenReturn("projectId");
        LinkRole linkRole = mock(LinkRole.class);
        when(linkRole.getId()).thenReturn("role");
        when(linkRole.getWorkItemTypeId()).thenReturn("type");
        when(polarionService.getHyperlinkRoles("projectId")).thenReturn(List.of(linkRole));

        when(workItemsDiffModel.getHyperlinkRoles()).thenReturn(List.of("", "type#role", "type#wrongHyperlinkRole"));
        when(context.getWorkItemsDiffModel()).thenReturn(workItemsDiffModel);

        mergeService.removeWrongHyperlinks(workItem, context, pair);

        assertTrue(hyperlinks.contains(allowedLink));
        assertFalse(hyperlinks.contains(forbiddenLink));
        assertFalse(hyperlinks.contains(wrongConfigLink));
        verify(context).reportEntry(eq(WARNING), eq(pair), anyString());
    }

    @Test
    void testInsertWorkItem() {
        IWorkItem workItem = mock(IWorkItem.class);
        when(workItem.getProjectId()).thenReturn("projectId");

        DocumentsMergeContext context = mock(DocumentsMergeContext.class);

        IModule targetModule = mockTargetModule();
        IModule sourceModule = mock(IModule.class);
        IModule externalModule = mock(IModule.class);

        when(targetModule.getProjectId()).thenReturn("projectId");

        when(context.getSourceModule()).thenReturn(sourceModule);
        when(context.getTargetModule()).thenReturn(targetModule);

        IModule.IStructureNode sourceNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode sourceParentNode = mock(IModule.IStructureNode.class);
        when(sourceNode.getParent()).thenReturn(sourceParentNode);
        when(sourceParentNode.getChildren()).thenReturn(List.of(sourceNode));
        when(sourceModule.getStructureNodeOfWI(any())).thenReturn(sourceNode);

        // Mock external module structure for the case when workItem belongs to external module
        IModule.IStructureNode externalNode = mock(IModule.IStructureNode.class);
        IModule.IStructureNode externalParentNode = mock(IModule.IStructureNode.class);
        when(externalModule.getStructureNodeOfWI(workItem)).thenReturn(externalNode);
        when(externalNode.getParent()).thenReturn(externalParentNode);
        when(externalParentNode.getChildren()).thenReturn(List.of(externalNode));

        ArrayList<DocumentsMergeContext.AffectedModule> affectedModules = new ArrayList<>();
        doAnswer(invocation -> affectedModules.add(invocation.getArgument(0))).when(context).addAffectedModule(any());

        // Case 1: referenced=false, module=null -> should NOT add to affectedModules
        when(workItem.getModule()).thenReturn(null);
        mergeService.insertWorkItem(workItem, context, false);
        assertEquals(0, affectedModules.size());

        // Case 2: referenced=false, module=targetModule -> should NOT add to affectedModules
        when(workItem.getModule()).thenReturn(targetModule);
        mergeService.insertWorkItem(workItem, context, false);
        assertEquals(0, affectedModules.size());

        // Case 3: referenced=true, module=externalModule -> should NOT add to affectedModules
        when(workItem.getModule()).thenReturn(externalModule);
        mergeService.insertWorkItem(workItem, context, true);
        assertEquals(0, affectedModules.size());

        // Case 4: referenced=false, module=externalModule -> SHOULD add to affectedModules
        mergeService.insertWorkItem(workItem, context, false);
        assertEquals(1, affectedModules.size());

        DocumentsMergeContext.AffectedModule affectedModule = affectedModules.getFirst();
        assertEquals(externalModule, affectedModule.getModule());
        assertEquals(workItem, affectedModule.getWorkItem());
        assertEquals(externalParentNode, affectedModule.getParentNode());
        assertEquals(0, affectedModule.getDestinationIndex());
    }

    @Test
    void testInsertNode() {
        IModule targetModule = mock(IModule.class);

        IDataService dataService = mock(IDataService.class);
        when(targetModule.getDataSvc()).thenReturn(dataService);

        IModule.IStructureNode rootNode = mock(IModule.IStructureNode.class);
        when(targetModule.getRootNode()).thenReturn(rootNode);

        IModule.IStructureNode parentRootNode = mock(IModule.IStructureNode.class);
        when(rootNode.getChildren()).thenReturn(List.of(parentRootNode));

        IModule.IStructureNode node = mock(IModule.IStructureNode.class);
        when(dataService.createStructureForTypeId(any(), anyString(), any())).thenReturn(node);

        IWorkItem workItem = mock(IWorkItem.class);

        mergeService.insertNode(workItem, targetModule, mock(IModule.IStructureNode.class), 1, false);
        verify(node, times(1)).setValue("workItem", workItem);
        verify(node, times(1)).setValue("external", false);

        mergeService.insertNode(workItem, targetModule, null, 1, true);
        verify(node, times(2)).setValue("workItem", workItem);
        verify(node, times(1)).setValue("external", true);

        IModule.IStructureNode structureNode = mock(IModule.IStructureNode.class);
        when(targetModule.getStructureNodeOfWI(workItem)).thenReturn(structureNode);
        mergeService.insertNode(workItem, targetModule, null, 5, true);
        verify(parentRootNode, times(1)).addChild(structureNode, 5);
    }

    @Test
    void testNotCorrespondingFieldTypesThrowsError() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project2", "space2", "doc2", "rev1", "rev1");

        CustomField sourceCustomFieldMock = mock(CustomField.class);
        IType sourceTypeMock = mock(IEnumType.class);
        when(sourceCustomFieldMock.getType()).thenReturn(sourceTypeMock);
        CustomField targetCustomFieldMock = mock(CustomField.class);
        IType targetTypeMock = mock(IListType.class);
        when(targetCustomFieldMock.getType()).thenReturn(targetTypeMock);
        CustomFieldsService customFieldsServiceMock = mock(CustomFieldsService.class);
        when(customFieldsServiceMock.getCustomField(argThat(obj -> obj instanceof IWorkItem workItem && workItem.getProjectId().equals("project1")), any())).thenReturn(sourceCustomFieldMock);
        when(customFieldsServiceMock.getCustomField(argThat(obj -> obj instanceof IWorkItem workItem && workItem.getProjectId().equals("project2")), any())).thenReturn(targetCustomFieldMock);
        IDataService dataServiceMock = mock(IDataService.class);
        when(dataServiceMock.getCustomFieldsService()).thenReturn(customFieldsServiceMock);
        ITrackerService trackerServiceMock = mock(ITrackerService.class);
        when(trackerServiceMock.getDataService()).thenReturn(dataServiceMock);
        when(polarionService.getTrackerService()).thenReturn(trackerServiceMock);

        IModule leftModule = mock(IModule.class);
        ILocation leftLocation = mock(ILocation.class);
        when(leftLocation.getLocationPath()).thenReturn("space1/doc1");
        when(leftModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        ILocation rightLocation = mock(ILocation.class);
        when(rightLocation.getLocationPath()).thenReturn("space2/doc2");
        when(rightModule.getModuleLocation()).thenReturn(rightLocation);
        lenient().when(rightModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);

        IWorkItem leftWorkItem = mock(IWorkItem.class);
        when(leftWorkItem.getId()).thenReturn("left");
        when(leftWorkItem.getProjectId()).thenReturn("project1");
        when(leftWorkItem.getLastRevision()).thenReturn("rev1");
        IPrototype prototype = mock(IPrototype.class);
        when(leftWorkItem.getPrototype()).thenReturn(prototype);

        IWorkItem rightWorkItem = mock(IWorkItem.class);
        when(rightWorkItem.getId()).thenReturn("right");
        when(rightWorkItem.getProjectId()).thenReturn("project2");
        when(rightWorkItem.getLastRevision()).thenReturn("rev1");

        List<MergeWorkItemsPair> workItemsPairs = new ArrayList<>();
        workItemsPairs.add(new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of()));
        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);

        List<DiffField> diffFields = new ArrayList<>();
        diffFields.add(DiffField.builder().key("testSteps").build());

        when(workItemsDiffModel.getDiffFields()).thenReturn(diffFields);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);
        DocumentsMergeParams mergeParams = new DocumentsMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, "any", LinkRoleDirection.DIRECT, null, "any", workItemsPairs, false, false);
        DocumentsMergeContext context = new DocumentsMergeContext(polarionService, doc1, doc2, mergeParams.getMergeDirection(), mergeParams.getLinkRole(), mergeParams.getLinkRoleDirection(), workItemsDiffModel, false)
                .setAllowReferencedWorkItemMerge(mergeParams.isAllowedReferencedWorkItemMerge());

        when(polarionService.getWorkItem("project1", "left", null)).thenReturn(leftWorkItem);
        when(polarionService.getWorkItem("project2", "right", null)).thenReturn(rightWorkItem);

        MergeWorkItemsPair pair = new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of());

        assertThrows(IllegalStateException.class, () -> mergeService.updateAndMoveItem(pair, context), "Can't merge fields with different types, check that fields with key 'testSteps' have the same type in source and target work item");
    }

    @Test
    void testCorrespondingFieldTypesDoesNotThrowError() {
        NamedSettingsRegistry.INSTANCE.register(List.of(new WorkItemsDiffSettings(settingsService)));
        DocumentIdentifier doc1 = new DocumentIdentifier("project1", "space1", "doc1", "rev1", "rev1");
        DocumentIdentifier doc2 = new DocumentIdentifier("project2", "space2", "doc2", "rev1", "rev1");

        CustomField sourceCustomFieldMock = mock(CustomField.class);
        IType sourceTypeMock = mock(IType.class);
        when(sourceCustomFieldMock.getType()).thenReturn(sourceTypeMock);
        CustomField targetCustomFieldMock = mock(CustomField.class);
        IType targetTypeMock = mock(IType.class);
        when(targetCustomFieldMock.getType()).thenReturn(targetTypeMock);
        CustomFieldsService customFieldsServiceMock = mock(CustomFieldsService.class);
        when(customFieldsServiceMock.getCustomField(argThat(obj -> obj instanceof IWorkItem workItem && workItem.getProjectId().equals("project1")), any())).thenReturn(sourceCustomFieldMock);
        when(customFieldsServiceMock.getCustomField(argThat(obj -> obj instanceof IWorkItem workItem && workItem.getProjectId().equals("project2")), any())).thenReturn(targetCustomFieldMock);
        IDataService dataServiceMock = mock(IDataService.class);
        when(dataServiceMock.getCustomFieldsService()).thenReturn(customFieldsServiceMock);
        ITrackerService trackerServiceMock = mock(ITrackerService.class);
        when(trackerServiceMock.getDataService()).thenReturn(dataServiceMock);
        when(polarionService.getTrackerService()).thenReturn(trackerServiceMock);

        IModule leftModule = mock(IModule.class);
        ILocation leftLocation = mock(ILocation.class);
        when(leftLocation.getLocationPath()).thenReturn("space1/doc1");
        when(leftModule.getModuleLocation()).thenReturn(leftLocation);
        lenient().when(leftModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc1)).thenReturn(leftModule);

        IModule rightModule = mock(IModule.class);
        ILocation rightLocation = mock(ILocation.class);
        when(rightLocation.getLocationPath()).thenReturn("space2/doc2");
        when(rightModule.getModuleLocation()).thenReturn(rightLocation);
        lenient().when(rightModule.getLastRevision()).thenReturn("rev1");
        when(polarionService.getModule(doc2)).thenReturn(rightModule);

        IWorkItem leftWorkItem = mock(IWorkItem.class);
        when(leftWorkItem.getId()).thenReturn("left");
        when(leftWorkItem.getProjectId()).thenReturn("project1");
        when(leftWorkItem.getLastRevision()).thenReturn("rev1");
        IPrototype prototype = mock(IPrototype.class);
        when(leftWorkItem.getPrototype()).thenReturn(prototype);

        IWorkItem rightWorkItem = mock(IWorkItem.class);
        when(rightWorkItem.getId()).thenReturn("right");
        when(rightWorkItem.getProjectId()).thenReturn("project2");
        when(rightWorkItem.getLastRevision()).thenReturn("rev1");

        List<MergeWorkItemsPair> workItemsPairs = new ArrayList<>();
        workItemsPairs.add(new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of()));
        WorkItemsDiffModel workItemsDiffModel = mock(WorkItemsDiffModel.class);

        List<DiffField> diffFields = new ArrayList<>();
        diffFields.add(DiffField.builder().key("testSteps").build());

        when(workItemsDiffModel.getDiffFields()).thenReturn(diffFields);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        when(polarionService.getLinkRoleById(anyString(), any())).thenReturn(linkRole);
        DocumentsMergeParams mergeParams = new DocumentsMergeParams(doc1, doc2, MergeDirection.LEFT_TO_RIGHT, "any", LinkRoleDirection.DIRECT, null, "any", workItemsPairs, false, false);
        DocumentsMergeContext context = new DocumentsMergeContext(polarionService, doc1, doc2, mergeParams.getMergeDirection(), mergeParams.getLinkRole(), mergeParams.getLinkRoleDirection(), workItemsDiffModel, false)
                .setAllowReferencedWorkItemMerge(mergeParams.isAllowedReferencedWorkItemMerge());

        when(polarionService.getWorkItem("project1", "left", null)).thenReturn(leftWorkItem);
        when(polarionService.getWorkItem("project2", "right", null)).thenReturn(rightWorkItem);

        MergeWorkItemsPair pair = new MergeWorkItemsPair(leftWorkItem, rightWorkItem, List.of());

        assertDoesNotThrow(() -> mergeService.updateAndMoveItem(pair, context));
    }

    @Test
    void testGetTestStepsData() {
        TestSteps testStepsMock = mock(TestSteps.class);

        ITestStepKeyOpt testStepKeyOptKey = mock(ITestStepKeyOpt.class);
        when(testStepKeyOptKey.getId()).thenReturn("key");
        ITestStepKeyOpt testStepKeyOptDescription = mock(ITestStepKeyOpt.class);
        when(testStepKeyOptDescription.getId()).thenReturn("description");
        ITestStepKeyOpt testStepKeyOptResult = mock(ITestStepKeyOpt.class);
        when(testStepKeyOptResult.getId()).thenReturn("result");
        when(testStepsMock.getKeys()).thenReturn(List.of(testStepKeyOptKey, testStepKeyOptDescription, testStepKeyOptResult));

        TestStep testStepMock = mock(TestStep.class);
        when(testStepMock.getValues()).thenReturn(List.of(Text.plain("key1"), Text.plain("description1"), Text.plain("result1")));
        when(testStepsMock.getSteps()).thenReturn(List.of(testStepMock));

        Map<String, List<?>> testStepsData = mergeService.getTestStepsData(testStepsMock);
        assertEquals(2, testStepsData.size());
        assertTrue(testStepsData.containsKey("keys"));
        assertTrue(testStepsData.containsKey("steps"));

        List<?> keys = testStepsData.get("keys");
        assertEquals(3, keys.size());
        assertEquals("key", keys.get(0));
        assertEquals("description", keys.get(1));
        assertEquals("result", keys.get(2));

        List<?> steps = testStepsData.get("steps");
        assertEquals(1, steps.size());

        List<?> step = (List<?>) ((Map<?,?>) steps.get(0)).get("values");
        assertEquals(3, step.size());
        assertEquals(Text.plain("key1"), step.get(0));
        assertEquals(Text.plain("description1"), step.get(1));
        assertEquals(Text.plain("result1"), step.get(2));
    }

    @Test
    void testPreProcessRichText() {
        MergeService mergeServiceSpy = spy(mergeService);

        IWorkItem source = mock(IWorkItem.class, RETURNS_DEEP_STUBS);
        IWorkItem target = mock(IWorkItem.class, RETURNS_DEEP_STUBS);

        DocumentsMergeContext context = mock(DocumentsMergeContext.class, RETURNS_DEEP_STUBS);
        String initialContent = "<span id=\"polarion-comment:42\"/><div>Some content</div>";
        String cutCommentsContent = "<div>Some content</div>";
        String commentsAtTheEndContent = "<div>Some content</div><span id=\"polarion-comment:67\"></span>";
        when(polarionService.replaceLinksToPairedWorkItems(eq(source), eq(target), nullable(String.class), anyString())).thenAnswer(invocation -> invocation.getArgument(3));

        assertEquals(cutCommentsContent, mergeServiceSpy.preProcessRichText(source, target, context, initialContent, "fieldId"));

        when(context.isPreserveComments()).thenReturn(true);
        assertEquals(cutCommentsContent, mergeServiceSpy.preProcessRichText(source, target, context, initialContent, "fieldId"));

        when(polarionService.getFieldValue(target, "fieldId")).thenReturn(Text.html("<div>Some target content</div><span id=\"polarion-comment:67\"></span>"));
        assertEquals(commentsAtTheEndContent, mergeServiceSpy.preProcessRichText(source, target, context, initialContent, "fieldId"));

        WorkItemsMergeContext wrongContext = mock(WorkItemsMergeContext.class, RETURNS_DEEP_STUBS);
        assertEquals(cutCommentsContent, mergeServiceSpy.preProcessRichText(source, target, wrongContext, initialContent, "fieldId"));

        verify(mergeServiceSpy, times(0)).copyRequiredModuleAttachments(any(), any(), any());

        doNothing().when(mergeServiceSpy).copyRequiredModuleAttachments(any(), any(), any());
        when(context.isCopyMissingDocumentAttachments()).thenReturn(true);
        mergeServiceSpy.preProcessRichText(source, target, context, initialContent, "fieldId");
        verify(mergeServiceSpy, times(1)).copyRequiredModuleAttachments(any(), any(), any());
    }

    @Test
    void testCopyRequiredModuleAttachments_noAttachmentsInContent() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        when(source.getModule()).thenReturn(sourceModule);
        when(target.getModule()).thenReturn(targetModule);

        String contentWithoutAttachments = "<div>Some text without attachments</div>";

        mergeService.copyRequiredModuleAttachments(source, target, contentWithoutAttachments);

        verify(targetModule, never()).getAttachment(anyString());
        verify(sourceModule, never()).getAttachment(anyString());
        verify(targetModule, never()).createAttachment(anyString(), anyString(), any());
    }

    @Test
    void testCopyRequiredModuleAttachments_singleAttachment_copiedSuccessfully() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        when(source.getModule()).thenReturn(sourceModule);
        when(target.getModule()).thenReturn(targetModule);

        IModuleAttachment sourceAttachment = mock(IModuleAttachment.class);
        when(sourceAttachment.getFileName()).thenReturn("image.png");
        when(sourceAttachment.getTitle()).thenReturn("Image Title");
        InputStream dataStream = mock(InputStream.class);
        when(sourceAttachment.getDataStream()).thenReturn(dataStream);

        when(sourceModule.getAttachment("image.png")).thenReturn(sourceAttachment);
        when(targetModule.getAttachment("image.png")).thenReturn(null);

        IModuleAttachment createdAttachment = mock(IModuleAttachment.class);
        when(targetModule.createAttachment("image.png", "Image Title", dataStream)).thenReturn(createdAttachment);

        String contentWithAttachment = "<div><img src=\"attachment:image.png\" alt=\"test\"/></div>";

        mergeService.copyRequiredModuleAttachments(source, target, contentWithAttachment);

        verify(targetModule).getAttachment("image.png");
        verify(sourceModule).getAttachment("image.png");
        verify(targetModule).createAttachment("image.png", "Image Title", dataStream);
        verify(createdAttachment).save();
    }

    @Test
    void testCopyRequiredModuleAttachments_attachmentAlreadyExistsInTarget_skipped() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        when(source.getModule()).thenReturn(sourceModule);
        when(target.getModule()).thenReturn(targetModule);

        IModuleAttachment existingTargetAttachment = mock(IModuleAttachment.class);
        when(targetModule.getAttachment("existing.png")).thenReturn(existingTargetAttachment);

        String contentWithAttachment = "<div><img src=\"attachment:existing.png\"/></div>";

        mergeService.copyRequiredModuleAttachments(source, target, contentWithAttachment);

        verify(targetModule).getAttachment("existing.png");
        verify(sourceModule, never()).getAttachment(anyString());
        verify(targetModule, never()).createAttachment(anyString(), anyString(), any());
    }

    @Test
    void testCopyRequiredModuleAttachments_attachmentNotInSourceModule_skipped() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        when(source.getModule()).thenReturn(sourceModule);
        when(target.getModule()).thenReturn(targetModule);

        when(targetModule.getAttachment("missing.png")).thenReturn(null);
        when(sourceModule.getAttachment("missing.png")).thenReturn(null);

        String contentWithAttachment = "<img src=\"attachment:missing.png\"/>";

        mergeService.copyRequiredModuleAttachments(source, target, contentWithAttachment);

        verify(targetModule).getAttachment("missing.png");
        verify(sourceModule).getAttachment("missing.png");
        verify(targetModule, never()).createAttachment(anyString(), anyString(), any());
    }

    @Test
    void testCopyRequiredModuleAttachments_multipleAttachments_processedCorrectly() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        when(source.getModule()).thenReturn(sourceModule);
        when(target.getModule()).thenReturn(targetModule);

        // First attachment - should be copied
        IModuleAttachment sourceAttachment1 = mock(IModuleAttachment.class);
        when(sourceAttachment1.getFileName()).thenReturn("new1.png");
        when(sourceAttachment1.getTitle()).thenReturn("New Image 1");
        InputStream dataStream1 = mock(InputStream.class);
        when(sourceAttachment1.getDataStream()).thenReturn(dataStream1);
        when(sourceModule.getAttachment("new1.png")).thenReturn(sourceAttachment1);
        when(targetModule.getAttachment("new1.png")).thenReturn(null);
        IModuleAttachment createdAttachment1 = mock(IModuleAttachment.class);
        when(targetModule.createAttachment("new1.png", "New Image 1", dataStream1)).thenReturn(createdAttachment1);

        // Second attachment - already exists in target
        IModuleAttachment existingAttachment = mock(IModuleAttachment.class);
        when(targetModule.getAttachment("existing.png")).thenReturn(existingAttachment);

        // Third attachment - should be copied
        IModuleAttachment sourceAttachment3 = mock(IModuleAttachment.class);
        when(sourceAttachment3.getFileName()).thenReturn("new2.jpg");
        when(sourceAttachment3.getTitle()).thenReturn("New Image 2");
        InputStream dataStream3 = mock(InputStream.class);
        when(sourceAttachment3.getDataStream()).thenReturn(dataStream3);
        when(sourceModule.getAttachment("new2.jpg")).thenReturn(sourceAttachment3);
        when(targetModule.getAttachment("new2.jpg")).thenReturn(null);
        IModuleAttachment createdAttachment3 = mock(IModuleAttachment.class);
        when(targetModule.createAttachment("new2.jpg", "New Image 2", dataStream3)).thenReturn(createdAttachment3);

        String contentWithMultipleAttachments = """
            <div>
                <img src="attachment:new1.png" alt="first"/>
                <img src="attachment:existing.png" alt="second"/>
                <img src="attachment:new2.jpg" alt="third"/>
            </div>
            """;

        mergeService.copyRequiredModuleAttachments(source, target, contentWithMultipleAttachments);

        verify(targetModule).getAttachment("new1.png");
        verify(targetModule).getAttachment("existing.png");
        verify(targetModule).getAttachment("new2.jpg");
        verify(targetModule).createAttachment("new1.png", "New Image 1", dataStream1);
        verify(targetModule).createAttachment("new2.jpg", "New Image 2", dataStream3);
        verify(createdAttachment1).save();
        verify(createdAttachment3).save();
        verify(sourceModule, never()).getAttachment("existing.png");
    }

    @Test
    void testCopyRequiredModuleAttachments_objectAlreadyExistsException_ignored() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        when(source.getModule()).thenReturn(sourceModule);
        when(target.getModule()).thenReturn(targetModule);

        IModuleAttachment sourceAttachment = mock(IModuleAttachment.class);
        when(sourceAttachment.getFileName()).thenReturn("duplicate.png");
        when(sourceAttachment.getTitle()).thenReturn("Duplicate");
        InputStream dataStream = mock(InputStream.class);
        when(sourceAttachment.getDataStream()).thenReturn(dataStream);

        when(sourceModule.getAttachment("duplicate.png")).thenReturn(sourceAttachment);
        when(targetModule.getAttachment("duplicate.png")).thenReturn(null);

        IModuleAttachment createdAttachment = mock(IModuleAttachment.class);
        when(targetModule.createAttachment("duplicate.png", "Duplicate", dataStream)).thenReturn(createdAttachment);

        ObjectAlreadyExistsException cause = mock(ObjectAlreadyExistsException.class);
        WrapperException wrapperException = new WrapperException(cause);
        doThrow(wrapperException).when(createdAttachment).save();

        String contentWithAttachment = "<img src=\"attachment:duplicate.png\"/>";

        // Should not throw - ObjectAlreadyExistsException should be ignored
        assertDoesNotThrow(() -> mergeService.copyRequiredModuleAttachments(source, target, contentWithAttachment));

        verify(createdAttachment).save();
    }

    @Test
    void testCopyRequiredModuleAttachments_wrapperExceptionWithOtherCause_rethrown() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        when(source.getModule()).thenReturn(sourceModule);
        when(target.getModule()).thenReturn(targetModule);

        IModuleAttachment sourceAttachment = mock(IModuleAttachment.class);
        when(sourceAttachment.getFileName()).thenReturn("error.png");
        when(sourceAttachment.getTitle()).thenReturn("Error Image");
        InputStream dataStream = mock(InputStream.class);
        when(sourceAttachment.getDataStream()).thenReturn(dataStream);

        when(sourceModule.getAttachment("error.png")).thenReturn(sourceAttachment);
        when(targetModule.getAttachment("error.png")).thenReturn(null);

        IModuleAttachment createdAttachment = mock(IModuleAttachment.class);
        when(targetModule.createAttachment("error.png", "Error Image", dataStream)).thenReturn(createdAttachment);

        RuntimeException otherCause = new RuntimeException("Some other error");
        WrapperException wrapperException = new WrapperException(otherCause);
        doThrow(wrapperException).when(createdAttachment).save();

        String contentWithAttachment = "<img src=\"attachment:error.png\"/>";

        // Should rethrow WrapperException when cause is not ObjectAlreadyExistsException
        assertThrows(WrapperException.class, () -> mergeService.copyRequiredModuleAttachments(source, target, contentWithAttachment));
    }

    @Test
    void testCopyRequiredModuleAttachments_imgTagVariations() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);

        when(source.getModule()).thenReturn(sourceModule);
        when(target.getModule()).thenReturn(targetModule);

        // Attachment with various img tag formats
        IModuleAttachment sourceAttachment = mock(IModuleAttachment.class);
        when(sourceAttachment.getFileName()).thenReturn("test.png");
        when(sourceAttachment.getTitle()).thenReturn("Test");
        InputStream dataStream = mock(InputStream.class);
        when(sourceAttachment.getDataStream()).thenReturn(dataStream);
        when(sourceModule.getAttachment("test.png")).thenReturn(sourceAttachment);
        when(targetModule.getAttachment("test.png")).thenReturn(null);
        IModuleAttachment createdAttachment = mock(IModuleAttachment.class);
        when(targetModule.createAttachment("test.png", "Test", dataStream)).thenReturn(createdAttachment);

        // Test img tag with attributes before src
        String contentWithAttributesBefore = "<img alt=\"test\" class=\"image\" src=\"attachment:test.png\"/>";

        mergeService.copyRequiredModuleAttachments(source, target, contentWithAttributesBefore);

        verify(targetModule).createAttachment("test.png", "Test", dataStream);
        verify(createdAttachment).save();
    }

    @Test
    void testPreProcessSourceRichText() {
        IWorkItem source = mock(IWorkItem.class, RETURNS_DEEP_STUBS);
        IWorkItem target = mock(IWorkItem.class, RETURNS_DEEP_STUBS);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class, RETURNS_DEEP_STUBS);
        when(pair.fieldSelectedForMerge(any())).thenReturn(true);

        DiffField richField = DiffField.builder().key("richTextField").wiTypeId("rich").build();
        when(context.getWorkItemsDiffModel().getDiffFields()).thenReturn(List.of(richField));
        when(context.getLinkRole()).thenReturn("duplicates");

        Text text = Text.html("<div><h1>Header</h1><p>Some <b>bold</b> text.</p><span id=\"polarion-comment:75\"><span id=\"polarion-comment:76\"/><span id=\"polarion-comment:77\"></span></div>");
        when(polarionService.getFieldValue(source, "richTextField")).thenReturn(text);

        MergeService mergeServiceSpy = spy(mergeService);
        doNothing().when(mergeServiceSpy).validateCustomFieldTypesAccordance(source, target, richField);
        when(polarionService.replaceLinksToPairedWorkItems(eq(source), eq(target), eq("duplicates"), anyString()))
                .thenAnswer(invocationOnMock -> invocationOnMock.getArgument(3));

        mergeServiceSpy.merge(source, target, context, pair);
        verify(polarionService, times(1)).setFieldValue(target, "richTextField", Text.html("<div><h1>Header</h1><p>Some <b>bold</b> text.</p></div>"));
    }

    @Test
    void testCopyAttachments() {
        IWorkItem source = mock(IWorkItem.class, RETURNS_DEEP_STUBS);
        IWorkItem target = mock(IWorkItem.class, RETURNS_DEEP_STUBS);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        MergeWorkItemsPair pair = mock(MergeWorkItemsPair.class, RETURNS_DEEP_STUBS);
        when(pair.fieldSelectedForMerge(any())).thenReturn(true);

        DiffField attachmentsField = DiffField.builder().key("attachments").wiTypeId("List").build();
        when(context.getWorkItemsDiffModel().getDiffFields()).thenReturn(List.of(attachmentsField));

        IAttachment sourceAttachment1 = mock(IAttachment.class);
        when(sourceAttachment1.getFileName()).thenReturn("file1.txt");
        when(sourceAttachment1.getTitle()).thenReturn("title1");
        IAttachment sourceAttachment2 = mock(IAttachment.class);
        when(sourceAttachment2.getFileName()).thenReturn("file2.txt");
        when(sourceAttachment2.getTitle()).thenReturn("title2");

        IAttachment targetAttachment = mock(IAttachment.class);

        when(source.getAttachments()).thenReturn(new PObjectListStub(List.of(sourceAttachment1, sourceAttachment2)));
        when(target.getAttachments()).thenReturn(new PObjectListStub(List.of(targetAttachment)));
        when(target.createAttachment(anyString(), anyString(), any())).thenReturn(targetAttachment);

        mergeService.merge(source, target, context, pair);

        verify(target, times(1)).deleteAttachment(any());
        verify(target, times(2)).createAttachment(anyString(), anyString(), nullable(InputStream.class));
    }

    private IModule mockTargetModule() {
        IModule module = mock(IModule.class, RETURNS_DEEP_STUBS);
        IDataService dataService = mock(IDataService.class);
        IModule.IStructureNode structureNode = mock(IModule.IStructureNode.class);
        when(dataService.createStructureForTypeId(nullable(IPObject.class), nullable(String.class), nullable(Map.class))).thenReturn(structureNode);
        when(module.getDataSvc()).thenReturn(dataService);
        return module;
    }

    private void mockCustomFields() {
        CustomField customFieldMock = mock(CustomField.class);
        IType customFieldType = mock(IType.class);
        when(customFieldMock.getType()).thenReturn(customFieldType);
        CustomFieldsService customFieldsServiceMock = mock(CustomFieldsService.class);
        when(customFieldsServiceMock.getCustomField(any(), any())).thenReturn(customFieldMock);
        IDataService dataServiceMock = mock(IDataService.class);
        when(dataServiceMock.getCustomFieldsService()).thenReturn(customFieldsServiceMock);
        ITrackerService trackerServiceMock = mock(ITrackerService.class);
        when(trackerServiceMock.getDataService()).thenReturn(dataServiceMock);
        when(polarionService.getTrackerService()).thenReturn(trackerServiceMock);
    }

    // ==================== mergeLinkedWorkItems() tests ====================

    @Test
    void testMergeLinkedWorkItems_emptyLinks() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        verify(target, never()).addLinkedItem(any(), any(), any(), anyBoolean());
    }

    @Test
    void testMergeLinkedWorkItems_filterByLinkedWorkItemRoles() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectB");

        ILinkedWorkItemStruct srcLink = createLinkedWorkItemStruct("roleA", "linkedItem1", "projectA");
        ILinkedWorkItemStruct srcLinkFiltered = createLinkedWorkItemStruct("roleB", "linkedItem2", "projectA");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(srcLink, srcLinkFiltered)));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(List.of("roleA"));
        when(context.getLinkRole()).thenReturn("pairRole");

        when(polarionService.getPairedWorkItems(any(IWorkItem.class), eq("projectB"), eq("pairRole"))).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        // Only roleA link should be processed, roleB should be filtered out
        verify(context, times(1)).reportEntry(eq(WARNING), eq(pair), anyString());
    }

    @Test
    void testMergeLinkedWorkItems_skipTargetLinkToSource() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        lenient().when(source.getProjectId()).thenReturn("projectA");
        when(source.getId()).thenReturn("WI-1");
        lenient().when(target.getProjectId()).thenReturn("projectA");

        // Target has a link pointing to source - should be skipped
        ILinkedWorkItemStruct targetLinkToSource = createLinkedWorkItemStruct("roleA", "WI-1", "projectA");
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(targetLinkToSource)));
        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        verify(target, never()).addLinkedItem(any(), any(), any(), anyBoolean());
    }

    @Test
    void testMergeLinkedWorkItems_sameLinkFoundSameProject_noRevisionChange() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectA");

        ILinkedWorkItemStruct srcLink = createLinkedWorkItemStructWithRevision("roleA", "linkedItem1", "projectA", "rev1");
        ILinkedWorkItemStruct targetLink = createLinkedWorkItemStructWithRevision("roleA", "linkedItem1", "projectA", "rev1");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(srcLink)));
        List<ILinkedWorkItemStruct> targetLinks = new ArrayList<>(List.of(targetLink));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(targetLinks);
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        // Same link with same revision - no changes needed
        verify(target, never()).addLinkedItem(any(), any(), any(), anyBoolean());
    }

    @Test
    void testMergeLinkedWorkItems_sameLinkFoundSameProject_revisionDiffers() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectA");

        ILinkedWorkItemStruct srcLink = createLinkedWorkItemStructWithRevision("roleA", "linkedItem1", "projectA", "rev2");
        ILinkedWorkItemStruct targetLink = createLinkedWorkItemStructWithRevision("roleA", "linkedItem1", "projectA", "rev1");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(srcLink)));
        List<ILinkedWorkItemStruct> targetLinks = new ArrayList<>(List.of(targetLink));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(targetLinks);
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        // Same link but different revision - should update
        verify(target, times(1)).addLinkedItem(any(IWorkItem.class), any(ILinkRoleOpt.class), eq("rev2"), eq(false));
    }

    @Test
    void testMergeLinkedWorkItems_targetLinkTo3rdProject_removed() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectB");

        // Target has a link to a 3rd project (not projectA or projectB)
        ILinkedWorkItemStruct targetLinkTo3rd = createLinkedWorkItemStruct("roleA", "linkedItem1", "projectC");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        List<ILinkedWorkItemStruct> targetLinks = new ArrayList<>(List.of(targetLinkTo3rd));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(targetLinks);
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        // Link to 3rd project should be removed
        assertTrue(targetLinks.isEmpty());
    }

    @Test
    void testMergeLinkedWorkItems_noInterlinkedItems_removed() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectB");
        IModule module = mock(IModule.class);
        lenient().when(target.getModule()).thenReturn(module);

        // Target has a link to its own project item
        ILinkedWorkItemStruct targetLink = createLinkedWorkItemStruct("roleA", "linkedItem1", "projectB");
        IWorkItem linkedItem = targetLink.getLinkedItem();
        lenient().when(linkedItem.getModule()).thenReturn(null);

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        List<ILinkedWorkItemStruct> targetLinks = new ArrayList<>(List.of(targetLink));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(targetLinks);
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());
        when(context.getLinkRole()).thenReturn("pairRole");

        // No paired work items found
        when(polarionService.getPairedWorkItems(linkedItem, "projectA", "pairRole")).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        // Non-interlinked target link should be removed
        assertTrue(targetLinks.isEmpty());
    }

    @Test
    void testMergeLinkedWorkItems_srcLinkSkippedWhenPointsToTarget() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        lenient().when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectA");
        when(target.getId()).thenReturn("WI-2");

        // Source has a link pointing to target - should be skipped
        ILinkedWorkItemStruct srcLinkToTarget = createLinkedWorkItemStruct("roleA", "WI-2", "projectA");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(srcLinkToTarget)));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        verify(target, never()).addLinkedItem(any(), any(), any(), anyBoolean());
    }

    @Test
    void testMergeLinkedWorkItems_srcLinkSameProject_pairedWorkItemFound() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectB");
        lenient().when(target.getId()).thenReturn("WI-target");

        ILinkedWorkItemStruct srcLink = createLinkedWorkItemStruct("roleA", "linkedItem1", "projectA");
        IWorkItem pairedWorkItem = mock(IWorkItem.class);
        when(pairedWorkItem.getRevision()).thenReturn("rev1");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(srcLink)));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());
        when(context.getLinkRole()).thenReturn("pairRole");

        when(polarionService.getPairedWorkItems(srcLink.getLinkedItem(), "projectB", "pairRole"))
                .thenReturn(List.of(pairedWorkItem));

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        verify(target, times(1)).addLinkedItem(eq(pairedWorkItem), any(ILinkRoleOpt.class), eq("rev1"), eq(false));
    }

    @Test
    void testMergeLinkedWorkItems_srcLinkSameProject_noPairedWorkItemFound() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectB");
        lenient().when(target.getId()).thenReturn("WI-target");

        ILinkedWorkItemStruct srcLink = createLinkedWorkItemStruct("roleA", "linkedItem1", "projectA");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(srcLink)));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());
        when(context.getLinkRole()).thenReturn("pairRole");

        when(polarionService.getPairedWorkItems(srcLink.getLinkedItem(), "projectB", "pairRole"))
                .thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        // No paired work item found - should report warning
        verify(context, times(1)).reportEntry(eq(WARNING), eq(pair), contains("cannot find opposite pair"));
        verify(target, never()).addLinkedItem(any(), any(), any(), anyBoolean());
    }

    @Test
    void testMergeLinkedWorkItems_srcLinkDifferentProject_addedDirectly() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectB");
        lenient().when(target.getId()).thenReturn("WI-target");

        // Source link to a 3rd project (not same as source)
        ILinkedWorkItemStruct srcLinkTo3rd = createLinkedWorkItemStructWithRevision("roleA", "linkedItem1", "projectC", "rev1");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(srcLinkTo3rd)));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>());
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        // Link to 3rd project should be added directly
        verify(target, times(1)).addLinkedItem(any(IWorkItem.class), any(ILinkRoleOpt.class), eq("rev1"), eq(false));
    }

    @Test
    void testMergeLinkedWorkItems_sameLinkTo3rdProjectBothSides() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        SettingsAwareMergeContext context = mock(SettingsAwareMergeContext.class, RETURNS_DEEP_STUBS);
        WorkItemsPair pair = mock(WorkItemsPair.class);

        when(source.getProjectId()).thenReturn("projectA");
        when(target.getProjectId()).thenReturn("projectB");

        // Both source and target have same link to 3rd project
        ILinkedWorkItemStruct srcLink = createLinkedWorkItemStructWithRevision("roleA", "linkedItem1", "projectC", "rev1");
        ILinkedWorkItemStruct targetLink = createLinkedWorkItemStructWithRevision("roleA", "linkedItem1", "projectC", "rev1");

        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new ArrayList<>(List.of(srcLink)));
        List<ILinkedWorkItemStruct> targetLinks = new ArrayList<>(List.of(targetLink));
        when(target.getLinkedWorkItemsStructsDirect()).thenReturn(targetLinks);
        when(context.getWorkItemsDiffModel().getLinkedWorkItemRoles()).thenReturn(Collections.emptyList());

        mergeService.mergeLinkedWorkItems(source, target, context, pair);

        // Same link to 3rd project exists on both sides - should be kept, not duplicated
        verify(target, never()).addLinkedItem(any(), any(), any(), anyBoolean());
        assertEquals(1, targetLinks.size());
    }

    // ==================== mergeAttachments() tests ====================

    @Test
    void testMergeAttachments_fileNamesMatch_noUpdateAttachmentReferences() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        MergeContext mergeContext = mock(MergeContext.class);

        IAttachment targetAttachment = mock(IAttachment.class);
        when(target.getAttachments()).thenReturn(new PObjectListStub(List.of(targetAttachment)));

        // Both source and created attachments have null URIs -> both resolve to "" -> matching
        IAttachment sourceAttachment = mock(IAttachment.class);
        when(sourceAttachment.getFileName()).thenReturn("image.png");
        when(sourceAttachment.getTitle()).thenReturn("Image");
        when(source.getAttachments()).thenReturn(new PObjectListStub(List.of(sourceAttachment)));

        IAttachment createdAttachment = mock(IAttachment.class);
        when(target.createAttachment(anyString(), anyString(), any())).thenReturn(createdAttachment);

        mergeService.mergeAttachments(source, target, mergeContext);

        verify(target).deleteAttachment(targetAttachment);
        verify(target).createAttachment("image.png", "Image", null);
        verify(createdAttachment).save();
        // File names match (both null URIs -> "") so updateAttachmentReferences should not be called
        verify(polarionService, never()).getAllWorkItemFields(anyString());
    }

    @Test
    void testMergeAttachments_deletesAllExistingTargetAttachments() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        MergeContext mergeContext = mock(MergeContext.class);

        IAttachment targetAttachment1 = mock(IAttachment.class);
        IAttachment targetAttachment2 = mock(IAttachment.class);
        when(target.getAttachments()).thenReturn(new PObjectListStub(List.of(targetAttachment1, targetAttachment2)));
        when(source.getAttachments()).thenReturn(new PObjectListStub(List.of()));

        mergeService.mergeAttachments(source, target, mergeContext);

        verify(target).deleteAttachment(targetAttachment1);
        verify(target).deleteAttachment(targetAttachment2);
    }

    @Test
    void testMergeAttachments_savesEachCreatedAttachment() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        MergeContext mergeContext = mock(MergeContext.class);
        when(target.getAttachments()).thenReturn(new PObjectListStub(List.of()));

        IAttachment sourceAttachment1 = mock(IAttachment.class);
        when(sourceAttachment1.getFileName()).thenReturn("a.png");
        when(sourceAttachment1.getTitle()).thenReturn("A");
        IAttachment sourceAttachment2 = mock(IAttachment.class);
        when(sourceAttachment2.getFileName()).thenReturn("b.png");
        when(sourceAttachment2.getTitle()).thenReturn("B");
        when(source.getAttachments()).thenReturn(new PObjectListStub(List.of(sourceAttachment1, sourceAttachment2)));

        IAttachment created1 = mock(IAttachment.class);
        IAttachment created2 = mock(IAttachment.class);
        when(target.createAttachment(eq("a.png"), anyString(), any())).thenReturn(created1);
        when(target.createAttachment(eq("b.png"), anyString(), any())).thenReturn(created2);

        mergeService.mergeAttachments(source, target, mergeContext);

        verify(created1).save();
        verify(created2).save();
    }

    @Test
    void testUpdateAttachmentReferences_replacesInRichTextFields() {
        IWorkItem target = mock(IWorkItem.class);
        when(target.getProjectId()).thenReturn("project1");

        WorkItemField richField = WorkItemField.builder().key("description").build();
        WorkItemField anotherRichField = WorkItemField.builder().key("testSteps").build();
        when(polarionService.getAllWorkItemFields("project1")).thenReturn(List.of(richField, anotherRichField));

        when(target.getValue("description")).thenReturn(Text.html("<p><img src=\"attachment:image.png\"/></p>"));
        when(target.getValue("testSteps")).thenReturn(Text.html("<p>See image.png here</p>"));

        mergeService.updateAttachmentReferences(target, Map.of("image.png", "image-1.png"));

        verify(target).setValue("description", Text.html("<p><img src=\"attachment:image-1.png\"/></p>"));
        verify(target).setValue("testSteps", Text.html("<p>See image-1.png here</p>"));
        verify(target).save();
    }

    @Test
    void testUpdateAttachmentReferences_skipsNonTextFields() {
        IWorkItem target = mock(IWorkItem.class);
        when(target.getProjectId()).thenReturn("project1");

        WorkItemField textField = WorkItemField.builder().key("description").build();
        WorkItemField nonTextField = WorkItemField.builder().key("status").build();
        WorkItemField nullField = WorkItemField.builder().key("nullField").build();
        when(polarionService.getAllWorkItemFields("project1")).thenReturn(List.of(textField, nonTextField, nullField));

        when(target.getValue("description")).thenReturn(Text.html("<img src=\"attachment:img.png\"/>"));
        when(target.getValue("status")).thenReturn("open");
        when(target.getValue("nullField")).thenReturn(null);

        mergeService.updateAttachmentReferences(target, Map.of("img.png", "img-1.png"));

        verify(target).setValue("description", Text.html("<img src=\"attachment:img-1.png\"/>"));
        verify(target, never()).setValue(eq("status"), any(Text.class));
        verify(target, never()).setValue(eq("nullField"), any());
        verify(target).save();
    }

    @Test
    void testUpdateAttachmentReferences_multipleReplacements() {
        IWorkItem target = mock(IWorkItem.class);
        when(target.getProjectId()).thenReturn("project1");

        WorkItemField field = WorkItemField.builder().key("description").build();
        when(polarionService.getAllWorkItemFields("project1")).thenReturn(List.of(field));

        when(target.getValue("description")).thenReturn(
                Text.html("<div><img src=\"attachment:a.png\"/><img src=\"attachment:b.png\"/></div>"));

        mergeService.updateAttachmentReferences(target, Map.of("a.png", "a-1.png", "b.png", "b-1.png"));

        verify(target).setValue("description", Text.html("<div><img src=\"attachment:a-1.png\"/><img src=\"attachment:b-1.png\"/></div>"));
        verify(target).save();
    }

    @Test
    void testMergeAttachments_fileNamesDiffer_updatesReferences() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        when(target.getProjectId()).thenReturn("project1");
        MergeContext mergeContext = mock(MergeContext.class);
        when(mergeContext.isUpdateAttachmentReferences()).thenReturn(true);

        when(target.getAttachments()).thenReturn(new PObjectListStub(List.of()));

        IAttachment sourceAttachment = mock(IAttachment.class);
        when(sourceAttachment.getFileName()).thenReturn("image.png");
        when(sourceAttachment.getTitle()).thenReturn("Image");
        when(source.getAttachments()).thenReturn(new PObjectListStub(List.of(sourceAttachment)));

        IAttachment createdAttachment = mock(IAttachment.class);
        when(target.createAttachment(anyString(), anyString(), any())).thenReturn(createdAttachment);

        // Spy mergeService to control getFileNameUriPart return values
        MergeService mergeServiceSpy = spy(mergeService);
        doReturn("image.png").when(mergeServiceSpy).getFileNameUriPart(sourceAttachment);
        doReturn("image-1.png").when(mergeServiceSpy).getFileNameUriPart(createdAttachment);

        WorkItemField field = WorkItemField.builder().key("description").build();
        when(polarionService.getAllWorkItemFields("project1")).thenReturn(List.of(field));
        when(target.getValue("description")).thenReturn(Text.html("<img src=\"attachment:image.png\"/>"));

        mergeServiceSpy.mergeAttachments(source, target, mergeContext);

        verify(createdAttachment).save();
        verify(target).setValue("description", Text.html("<img src=\"attachment:image-1.png\"/>"));
        verify(target).save();
    }

    @Test
    void testMergeAttachments_fileNamesDiffer_updateReferencesDisabled_noUpdate() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        MergeContext mergeContext = mock(MergeContext.class);
        when(mergeContext.isUpdateAttachmentReferences()).thenReturn(false);

        when(target.getAttachments()).thenReturn(new PObjectListStub(List.of()));

        IAttachment sourceAttachment = mock(IAttachment.class);
        when(sourceAttachment.getFileName()).thenReturn("image.png");
        when(sourceAttachment.getTitle()).thenReturn("Image");
        when(source.getAttachments()).thenReturn(new PObjectListStub(List.of(sourceAttachment)));

        IAttachment createdAttachment = mock(IAttachment.class);
        when(target.createAttachment(anyString(), anyString(), any())).thenReturn(createdAttachment);

        MergeService mergeServiceSpy = spy(mergeService);
        doReturn("image.png").when(mergeServiceSpy).getFileNameUriPart(sourceAttachment);
        doReturn("image-1.png").when(mergeServiceSpy).getFileNameUriPart(createdAttachment);

        mergeServiceSpy.mergeAttachments(source, target, mergeContext);

        verify(createdAttachment).save();
        // fileNamesMapping is non-empty but flag is false -> no update
        verify(polarionService, never()).getAllWorkItemFields(anyString());
        verify(target, never()).save();
    }

    @Test
    void testGetFileNameUriPart_nullUri() {
        IAttachment attachment = mock(IAttachment.class);
        assertEquals("", mergeService.getFileNameUriPart(attachment));
    }

    // ==================== orderForMerge() tests ====================

    @Test
    void testOrderForMerge_attachmentsMovedToEnd() {
        List<DiffField> fields = List.of(
                DiffField.builder().key("attachments").build(),
                DiffField.builder().key("description").build(),
                DiffField.builder().key("status").build()
        );

        List<DiffField> ordered = mergeService.orderForMerge(fields);

        assertEquals("description", ordered.get(0).getKey());
        assertEquals("status", ordered.get(1).getKey());
        assertEquals("attachments", ordered.get(2).getKey());
    }

    @Test
    void testOrderForMerge_noAttachments_notModified() {
        List<DiffField> fields = List.of(
                DiffField.builder().key("status").build(),
                DiffField.builder().key("description").build(),
                DiffField.builder().key("author").build()
        );

        List<DiffField> ordered = mergeService.orderForMerge(fields);

        assertEquals("status", ordered.get(0).getKey());
        assertEquals("description", ordered.get(1).getKey());
        assertEquals("author", ordered.get(2).getKey());
    }

    @Test
    void testOrderForMerge_onlyAttachments() {
        List<DiffField> fields = List.of(DiffField.builder().key("attachments").build());

        List<DiffField> ordered = mergeService.orderForMerge(fields);

        assertEquals(1, ordered.size());
        assertEquals("attachments", ordered.get(0).getKey());
    }

    @Test
    void testOrderForMerge_emptyList() {
        List<DiffField> ordered = mergeService.orderForMerge(List.of());
        assertTrue(ordered.isEmpty());
    }

    @Test
    void testOrderForMerge_attachmentsAlreadyLast() {
        List<DiffField> fields = List.of(
                DiffField.builder().key("author").build(),
                DiffField.builder().key("description").build(),
                DiffField.builder().key("attachments").build()
        );

        List<DiffField> ordered = mergeService.orderForMerge(fields);

        assertEquals("author", ordered.get(0).getKey());
        assertEquals("description", ordered.get(1).getKey());
        assertEquals("attachments", ordered.get(2).getKey());
    }

    private ILinkedWorkItemStruct createLinkedWorkItemStruct(String roleId, String linkedItemId, String linkedItemProjectId) {
        return createLinkedWorkItemStructWithRevision(roleId, linkedItemId, linkedItemProjectId, null);
    }

    private ILinkedWorkItemStruct createLinkedWorkItemStructWithRevision(String roleId, String linkedItemId, String linkedItemProjectId, String revision) {
        ILinkedWorkItemStruct link = mock(ILinkedWorkItemStruct.class);
        ILinkRoleOpt linkRole = mock(ILinkRoleOpt.class);
        lenient().when(linkRole.getId()).thenReturn(roleId);
        lenient().when(link.getLinkRole()).thenReturn(linkRole);

        IWorkItem linkedItem = mock(IWorkItem.class);
        lenient().when(linkedItem.getId()).thenReturn(linkedItemId);
        lenient().when(linkedItem.getProjectId()).thenReturn(linkedItemProjectId);
        lenient().when(link.getLinkedItem()).thenReturn(linkedItem);

        lenient().when(link.getRevision()).thenReturn(revision);
        lenient().when(link.isSuspect()).thenReturn(false);

        return link;
    }

    @Test
    void testResolveWorkItemLinksUsesTheItemMappingForAnUnpairedCopy() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IWorkItem linkedItem = mock(IWorkItem.class);
        when(linkedItem.getId()).thenReturn("SOURCE-1");
        IWorkItem copyOfLinkedItem = mock(IWorkItem.class);
        DocumentsChapterMergeContext context = mock(DocumentsChapterMergeContext.class);
        when(context.getItemMapping()).thenReturn(Map.of("SOURCE-1", copyOfLinkedItem));
        when(polarionService.rewriteWorkItemLinks(eq(source), eq("<p>html</p>"), any())).thenAnswer(invocation -> {
            // the counterpart of a link is looked up in the mapping the copy collected, not by a link role
            UnaryOperator<IWorkItem> counterpartResolver = invocation.getArgument(2);
            assertEquals(copyOfLinkedItem, counterpartResolver.apply(linkedItem));
            return "<p>rewritten</p>";
        });

        assertEquals("<p>rewritten</p>", mergeService.resolveWorkItemLinks(source, target, context, "<p>html</p>"));
        verify(polarionService, never()).replaceLinksToPairedWorkItems(any(), any(), anyString(), anyString());
    }

    @Test
    void testResolveWorkItemLinksStillSeeksPairsForADocumentsMerge() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        when(context.getLinkRole()).thenReturn("relates_to");
        when(polarionService.replaceLinksToPairedWorkItems(source, target, "relates_to", "<p>html</p>")).thenReturn("<p>paired</p>");

        assertEquals("<p>paired</p>", mergeService.resolveWorkItemLinks(source, target, context, "<p>html</p>"));
        verify(polarionService, never()).rewriteWorkItemLinks(any(), anyString(), any());
    }

    @Test
    void testUnpairedCopyCarriesLinksOverAndPointsThemToCopiesWhereThereAreAny() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        when(target.getId()).thenReturn("TARGET-1");

        IWorkItem linkedCopied = mock(IWorkItem.class);
        when(linkedCopied.getId()).thenReturn("SOURCE-2");
        IWorkItem linkedOutside = mock(IWorkItem.class);
        when(linkedOutside.getId()).thenReturn("SOURCE-3");
        IWorkItem copyOfLinked = mock(IWorkItem.class);
        when(copyOfLinked.getId()).thenReturn("TARGET-2");

        ILinkRoleOpt role = mock(ILinkRoleOpt.class);
        ILinkedWorkItemStruct linkToCopied = mock(ILinkedWorkItemStruct.class);
        when(linkToCopied.getLinkedItem()).thenReturn(linkedCopied);
        when(linkToCopied.getLinkRole()).thenReturn(role);
        ILinkedWorkItemStruct linkOutside = mock(ILinkedWorkItemStruct.class);
        when(linkOutside.getLinkedItem()).thenReturn(linkedOutside);
        when(linkOutside.getLinkRole()).thenReturn(role);
        when(linkOutside.getRevision()).thenReturn("42");
        when(source.getLinkedWorkItemsStructsDirect()).thenReturn(new PObjectListStub(List.of(linkToCopied, linkOutside)));

        DocumentsChapterMergeContext context = mock(DocumentsChapterMergeContext.class);
        when(context.getItemMapping()).thenReturn(Map.of("SOURCE-2", copyOfLinked));
        when(context.getWorkItemsDiffModel()).thenReturn(WorkItemsDiffModel.builder().build());

        mergeService.copyLinkedWorkItemsUnpaired(source, target, context, context);

        verify(target).addLinkedItem(copyOfLinked, role, null, false);
        verify(target).addLinkedItem(linkedOutside, role, "42", false);
    }

    @Test
    void testCopyModuleAttachmentsTakesTheDocumentsDirectly() {
        IModule sourceModule = mock(IModule.class);
        IModule targetModule = mock(IModule.class);
        IModuleAttachment sourceAttachment = mock(IModuleAttachment.class);
        when(sourceAttachment.getFileName()).thenReturn("picture.png");
        when(sourceAttachment.getTitle()).thenReturn("Picture");
        when(sourceModule.getAttachment("picture.png")).thenReturn(sourceAttachment);
        when(targetModule.getAttachment("picture.png")).thenReturn(null);
        IModuleAttachment createdAttachment = mock(IModuleAttachment.class);
        when(targetModule.createAttachment(anyString(), anyString(), any())).thenReturn(createdAttachment);

        mergeService.copyModuleAttachments(sourceModule, targetModule, "<img src=\"attachment:picture.png\"/>");

        verify(createdAttachment).save();
    }

    @Test
    void testListFieldValuesAreAddedOneByOneBecausePolarionRefusesToSetAListAtOnce() {
        IWorkItem target = mock(IWorkItem.class);
        List<Object> targetValues = new ArrayList<>(List.of("old"));
        when(polarionService.getFieldValue(target, "categories")).thenReturn(targetValues);

        mergeService.mergeListField(target, "categories", List.of("first", "second"));

        assertEquals(List.of("first", "second"), targetValues);
        // 'List fields can never be set' - the list the field already holds is the one which gets the values
        verify(polarionService, never()).setFieldValue(eq(target), eq("categories"), any());
    }

    @Test
    void testListFieldIsEmptiedWhenTheSourceHasNoValues() {
        IWorkItem target = mock(IWorkItem.class);
        List<Object> targetValues = new ArrayList<>(List.of("old"));
        when(polarionService.getFieldValue(target, "categories")).thenReturn(targetValues);

        mergeService.mergeListField(target, "categories", null);

        assertTrue(targetValues.isEmpty());
    }

    @Test
    void testIsListFieldFollowsTheTypeOfTheField() {
        IWorkItem workItem = mock(IWorkItem.class);
        IListType listType = mock(IListType.class);
        IType singleValueType = mock(IType.class);
        when(workItem.getFieldType("categories")).thenReturn(listType);
        when(workItem.getFieldType("title")).thenReturn(singleValueType);

        assertTrue(mergeService.isListField(workItem, "categories"));
        assertFalse(mergeService.isListField(workItem, "title"));
    }

    @Test
    void testACopyWritesAListFieldThroughTheListItAlreadyHolds() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IListType listType = mock(IListType.class);
        when(target.getFieldType("categories")).thenReturn(listType);
        IPrototype prototype = mock(IPrototype.class);
        when(prototype.isKeyDefined("categories")).thenReturn(true);
        when(source.getPrototype()).thenReturn(prototype);
        List<Object> targetValues = new ArrayList<>();
        when(polarionService.getFieldValue(target, "categories")).thenReturn(targetValues);
        when(polarionService.getFieldValue(source, "categories")).thenReturn(List.of("safety"));

        DocumentsChapterMergeContext context = mock(DocumentsChapterMergeContext.class);
        when(context.getWorkItemsDiffModel()).thenReturn(WorkItemsDiffModel.builder().diffFields(new ArrayList<>(List.of(DiffField.builder().key("categories").build()))).build());

        mergeService.merge(source, target, context, null);

        assertEquals(List.of("safety"), targetValues);
        verify(polarionService, never()).setFieldValue(eq(target), eq("categories"), any());
    }

    @Test
    void testAMergeOfAnExistingWorkItemSetsAListFieldTheWayItAlwaysDid() {
        // the list of a work item which already exists is written through the generic PolarionService, which
        // converts the values into the target project - and the types of the field are checked before that
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IListType listType = mock(IListType.class);
        lenient().when(target.getFieldType("categories")).thenReturn(listType);
        IPrototype prototype = mock(IPrototype.class);
        when(prototype.isKeyDefined("categories")).thenReturn(true);
        when(source.getPrototype()).thenReturn(prototype);
        when(polarionService.getFieldValue(source, "categories")).thenReturn(List.of("safety"));

        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        when(context.getWorkItemsDiffModel()).thenReturn(WorkItemsDiffModel.builder().diffFields(new ArrayList<>(List.of(DiffField.builder().key("categories").build()))).build());

        mergeService.merge(source, target, context, null);

        verify(polarionService).setFieldValue(target, "categories", List.of("safety"));
    }

    @Test
    void testTheOutlineNumberIsNeverMerged() {
        // A diff configuration may list the outline number. A pair which differs in it only (a moved work item) has
        // no field selection, which counts as all fields selected: the outline number is still not written.
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IPrototype prototype = mock(IPrototype.class);
        when(prototype.isKeyDefined("title")).thenReturn(true);
        when(source.getPrototype()).thenReturn(prototype);
        when(polarionService.getFieldValue(source, "title")).thenReturn("Title");

        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        when(context.getWorkItemsDiffModel()).thenReturn(WorkItemsDiffModel.builder()
                .diffFields(new ArrayList<>(List.of(DiffField.OUTLINE_NUMBER, DiffField.builder().key("title").build()))).build());
        MergeWorkItemsPair pair = new MergeWorkItemsPair(source, target, List.of());

        mergeService.merge(source, target, context, pair);

        verify(polarionService, never()).getFieldValue(source, "outlineNumber");
        verify(polarionService, never()).setFieldValue(eq(target), eq("outlineNumber"), any());
        verify(polarionService).setFieldValue(target, "title", "Title");
    }

    @Test
    void testAListFieldOfADifferentTypeIsNotCopiedIntoTheTargetProject() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        IListType listType = mock(IListType.class);
        lenient().when(target.getFieldType("customList")).thenReturn(listType);
        IPrototype prototype = mock(IPrototype.class);
        when(prototype.isKeyDefined("customList")).thenReturn(false); // a custom field, so its types are compared
        when(source.getPrototype()).thenReturn(prototype);
        CustomField sourceCustomField = mock(CustomField.class);
        IListType sourceFieldType = mock(IListType.class);
        when(sourceCustomField.getType()).thenReturn(sourceFieldType);
        CustomField targetCustomField = mock(CustomField.class);
        IEnumType targetFieldType = mock(IEnumType.class);
        when(targetCustomField.getType()).thenReturn(targetFieldType);
        CustomFieldsService customFieldsService = mock(CustomFieldsService.class);
        when(customFieldsService.getCustomField(source, "customList")).thenReturn(sourceCustomField);
        when(customFieldsService.getCustomField(target, "customList")).thenReturn(targetCustomField);
        IDataService dataService = mock(IDataService.class);
        when(dataService.getCustomFieldsService()).thenReturn(customFieldsService);
        ITrackerService trackerService = mock(ITrackerService.class);
        when(trackerService.getDataService()).thenReturn(dataService);
        when(polarionService.getTrackerService()).thenReturn(trackerService);
        List<Object> targetValues = new ArrayList<>(List.of("kept"));
        lenient().when(polarionService.getFieldValue(target, "customList")).thenReturn(targetValues);

        DocumentsChapterMergeContext context = mock(DocumentsChapterMergeContext.class);
        when(context.getWorkItemsDiffModel()).thenReturn(WorkItemsDiffModel.builder().diffFields(new ArrayList<>(List.of(DiffField.builder().key("customList").build()))).build());

        mergeService.merge(source, target, context, null);

        assertEquals(List.of("kept"), targetValues);
        verify(context).reportEntry(eq(WARNING), any(WorkItemsPair.class), contains("field 'customList' could not be copied"));
    }

    @Test
    void testAFieldWhichCannotBeCopiedCostsThatFieldOnlyWhenCopyingWithoutPairs() {
        IWorkItem source = mock(IWorkItem.class);
        when(source.getId()).thenReturn("SOURCE-1");
        IWorkItem target = mock(IWorkItem.class);
        IPrototype prototype = mock(IPrototype.class);
        when(prototype.isKeyDefined("title")).thenReturn(true); // a standard field, so no custom field check is due
        when(source.getPrototype()).thenReturn(prototype);
        when(polarionService.getFieldValue(source, "broken")).thenThrow(new IllegalStateException("no such field"));
        when(polarionService.getFieldValue(source, "title")).thenReturn("Title of the copied item");

        DocumentsChapterMergeContext context = mock(DocumentsChapterMergeContext.class);
        when(context.getWorkItemsDiffModel()).thenReturn(WorkItemsDiffModel.builder()
                .diffFields(new ArrayList<>(List.of(DiffField.builder().key("broken").build(), DiffField.builder().key("title").build())))
                .build());

        mergeService.merge(source, target, context, null);

        // the item keeps the fields which could be copied...
        verify(polarionService).setFieldValue(target, "title", "Title of the copied item");
        verify(target).save();
        // ...and the one which could not is reported
        verify(context).reportEntry(eq(WARNING), any(WorkItemsPair.class), contains("field 'broken' could not be copied"));
    }

    @Test
    void testAFieldWhichCannotBeMergedStillFailsAPairedMerge() {
        IWorkItem source = mock(IWorkItem.class);
        IWorkItem target = mock(IWorkItem.class);
        when(polarionService.getFieldValue(source, "broken")).thenThrow(new IllegalStateException("no such field"));

        DocumentsMergeContext context = mock(DocumentsMergeContext.class);
        when(context.getWorkItemsDiffModel()).thenReturn(WorkItemsDiffModel.builder().diffFields(new ArrayList<>(List.of(DiffField.builder().key("broken").build()))).build());

        assertThrows(IllegalStateException.class, () -> mergeService.merge(source, target, context, null));
    }

    @Test
    void testTheCommentMarkersOfACopyArePointedAtTheCopiedComments() {
        DocumentsChapterMergeContext context = mock(DocumentsChapterMergeContext.class);
        when(context.getCommentIdMapping()).thenReturn(Map.of("5", "17"));

        String resolved = mergeService.resolveComments(context, "<p>Commented<span id=\"polarion-comment:5\"></span> text</p>");

        assertEquals("<p>Commented<span id=\"polarion-comment:17\"></span> text</p>", resolved);
    }

    @Test
    void testTheCommentMarkersOfAPairedMergeAreStillRemoved() {
        DocumentsMergeContext context = mock(DocumentsMergeContext.class);

        String resolved = mergeService.resolveComments(context, "<p>Commented<span id=\"polarion-comment:5\"></span> text</p>");

        assertEquals("<p>Commented text</p>", resolved);
    }
}
