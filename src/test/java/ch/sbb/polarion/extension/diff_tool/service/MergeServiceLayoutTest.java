package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.report.MergeReport;
import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsLayoutMergeParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LayoutMergeSelection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeDirection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeResult;
import com.polarion.alm.shared.api.transaction.RunnableInWriteTransaction;
import com.polarion.alm.shared.api.transaction.TransactionalExecutor;
import com.polarion.alm.shared.api.transaction.WriteTransaction;
import com.polarion.alm.tracker.model.IDocumentPermissions;
import com.polarion.alm.tracker.model.IModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MergeServiceLayoutTest {

    private PolarionService polarionService;
    private DocumentLayoutMergeService documentLayoutMergeService;
    private MergeService mergeService;
    private IModule sourceModule;
    private IModule targetModule;
    private IDocumentPermissions sourcePermissions;
    private IDocumentPermissions targetPermissions;
    private DocumentIdentifier left;
    private DocumentIdentifier right;
    private List<LayoutMergeSelection> layouts;
    private MockedStatic<TransactionalExecutor> transactionalExecutor;

    @BeforeEach
    void init() {
        polarionService = mock(PolarionService.class);
        documentLayoutMergeService = mock(DocumentLayoutMergeService.class);
        mergeService = new MergeService(polarionService, documentLayoutMergeService);

        left = DocumentIdentifier.builder().projectId("p1").spaceId("s").name("source").moduleXmlRevision("10").build();
        right = DocumentIdentifier.builder().projectId("p2").spaceId("s").name("target").moduleXmlRevision("20").build();
        sourceModule = mock(IModule.class);
        targetModule = mock(IModule.class);
        when(sourceModule.getLastRevision()).thenReturn("10");
        when(targetModule.getLastRevision()).thenReturn("20");
        when(targetModule.getProjectId()).thenReturn("p2");
        when(polarionService.getModule(left)).thenReturn(sourceModule);
        when(polarionService.getModule(right)).thenReturn(targetModule);
        when(polarionService.userAuthorizedForMerge("p2")).thenReturn(true);
        sourcePermissions = mock(IDocumentPermissions.class);
        targetPermissions = mock(IDocumentPermissions.class);
        when(sourceModule.can()).thenReturn(sourcePermissions);
        when(targetModule.can()).thenReturn(targetPermissions);
        when(sourcePermissions.manageDocument()).thenReturn(true);
        when(targetPermissions.manageDocument()).thenReturn(true);
        LayoutMergeSelection selection = LayoutMergeSelection.builder().typeId("requirement").layouter(true).build();
        layouts = List.of(selection);

        transactionalExecutor = mockStatic(TransactionalExecutor.class);
        transactionalExecutor.when(() -> TransactionalExecutor.executeInWriteTransaction(any())).thenAnswer(invocation -> {
            RunnableInWriteTransaction<?> runnable = invocation.getArgument(0);
            WriteTransaction transaction = mock(WriteTransaction.class);
            return runnable.run(transaction);
        });
    }

    @AfterEach
    void tearDown() {
        transactionalExecutor.close();
    }

    @Test
    void testChangedLayoutIsSaved() {
        doAnswer(invocation -> {
            DocumentsLayoutMergeContext context = invocation.getArgument(3);
            context.reportEntry(MergeReport.OperationResultType.MODIFIED, "requirement", "layouter set to 'section'");
            return null;
        }).when(documentLayoutMergeService).mergeLayouts(eq(sourceModule), eq(targetModule), eq(layouts), any());

        MergeResult result = mergeService.mergeDocumentsLayout(params(MergeDirection.LEFT_TO_RIGHT));

        assertTrue(result.isSuccess());
        assertEquals(1, result.getMergeReport().getModified().size());
        verify(targetModule).save();
    }

    @Test
    void testNothingChangedIsNotSaved() {
        MergeResult result = mergeService.mergeDocumentsLayout(params(MergeDirection.LEFT_TO_RIGHT));

        assertFalse(result.isSuccess());
        verify(documentLayoutMergeService).mergeLayouts(eq(sourceModule), eq(targetModule), eq(layouts), any());
        verify(targetModule, never()).save();
    }

    @Test
    void testRightToLeftMergesIntoTheLeftDocument() {
        when(sourceModule.getProjectId()).thenReturn("p1");
        when(polarionService.userAuthorizedForMerge("p1")).thenReturn(true);

        mergeService.mergeDocumentsLayout(params(MergeDirection.RIGHT_TO_LEFT));

        verify(documentLayoutMergeService).mergeLayouts(eq(targetModule), eq(sourceModule), eq(layouts), any());
    }

    @Test
    void testChangedTargetIsRefused() {
        when(targetModule.getLastRevision()).thenReturn("21");

        MergeResult result = mergeService.mergeDocumentsLayout(params(MergeDirection.LEFT_TO_RIGHT));

        assertFalse(result.isSuccess());
        assertTrue(result.isTargetModuleHasStructuralChanges());
        verify(documentLayoutMergeService, never()).mergeLayouts(any(), any(), any(), any());
    }

    @Test
    void testChangedSourceIsRefused() {
        when(sourceModule.getLastRevision()).thenReturn("11");

        MergeResult result = mergeService.mergeDocumentsLayout(params(MergeDirection.LEFT_TO_RIGHT));

        assertFalse(result.isSuccess());
        assertTrue(result.isSourceModuleHasStructuralChanges());
        verify(documentLayoutMergeService, never()).mergeLayouts(any(), any(), any(), any());
    }

    @Test
    void testSourceWithoutRevisionIsRefused() {
        left.setModuleXmlRevision(null);

        MergeResult result = mergeService.mergeDocumentsLayout(params(MergeDirection.LEFT_TO_RIGHT));

        assertFalse(result.isSuccess());
        assertTrue(result.isSourceModuleHasStructuralChanges());
        verify(documentLayoutMergeService, never()).mergeLayouts(any(), any(), any(), any());
    }

    @Test
    void testUnauthorizedUserIsRefused() {
        when(polarionService.userAuthorizedForMerge("p2")).thenReturn(false);

        MergeResult result = mergeService.mergeDocumentsLayout(params(MergeDirection.LEFT_TO_RIGHT));

        assertFalse(result.isSuccess());
        assertTrue(result.isMergeNotAuthorized());
        verify(documentLayoutMergeService, never()).mergeLayouts(any(), any(), any(), any());
    }

    @Test
    void testUserWhoMayNotManageTheTargetDocumentIsRefused() {
        when(targetPermissions.manageDocument()).thenReturn(false);

        MergeResult result = mergeService.mergeDocumentsLayout(params(MergeDirection.LEFT_TO_RIGHT));

        assertFalse(result.isSuccess());
        assertTrue(result.isTargetModuleNotModifiable());
        verify(documentLayoutMergeService, never()).mergeLayouts(any(), any(), any(), any());
    }

    @Test
    void testRightToLeftAsksForThePermissionOnTheLeftDocument() {
        when(sourceModule.getProjectId()).thenReturn("p1");
        when(polarionService.userAuthorizedForMerge("p1")).thenReturn(true);
        when(sourcePermissions.manageDocument()).thenReturn(false);

        MergeResult result = mergeService.mergeDocumentsLayout(params(MergeDirection.RIGHT_TO_LEFT));

        assertTrue(result.isTargetModuleNotModifiable());
        verify(documentLayoutMergeService, never()).mergeLayouts(any(), any(), any(), any());
    }

    private DocumentsLayoutMergeParams params(MergeDirection direction) {
        return DocumentsLayoutMergeParams.builder().leftDocument(left).rightDocument(right).mergeDirection(direction).layouts(layouts).build();
    }
}
