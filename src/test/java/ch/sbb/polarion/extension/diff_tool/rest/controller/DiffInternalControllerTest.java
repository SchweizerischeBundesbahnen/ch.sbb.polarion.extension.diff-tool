package ch.sbb.polarion.extension.diff_tool.rest.controller;

import ch.sbb.polarion.extension.diff_tool.rest.DiffToolRestApplication;
import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsDiff;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsDiffParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsLayoutDiff;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentsLayoutDiffParams;
import ch.sbb.polarion.extension.diff_tool.service.DiffService;
import ch.sbb.polarion.extension.diff_tool.service.PolarionService;
import ch.sbb.polarion.extension.diff_tool.service.queue.ExecutionQueueService;
import ch.sbb.polarion.extension.diff_tool.service.queue.FeatureExecutionTask;
import ch.sbb.polarion.extension.diff_tool.util.TestUtils;
import com.polarion.platform.security.ISecurityService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import jakarta.ws.rs.BadRequestException;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DiffInternalControllerTest {

    private DiffInternalController controller;
    private DiffService diffService;
    private MockedConstruction<PolarionService> polarionServiceConstruction;
    private MockedStatic<DiffToolRestApplication> mockedApp;

    @BeforeEach
    void setUp() throws Exception {
        polarionServiceConstruction = TestUtils.mockPolarionServiceConstruction();

        ExecutionQueueService queue = mock(ExecutionQueueService.class);
        lenient().when(queue.executeAndWait(any(FeatureExecutionTask.class))).thenAnswer(inv -> {
            FeatureExecutionTask<?> task = inv.getArgument(0);
            return task.getTask().call();
        });

        mockedApp = mockStatic(DiffToolRestApplication.class);
        mockedApp.when(DiffToolRestApplication::getExecutionService).thenReturn(queue);

        controller = new DiffInternalController();
        ISecurityService securityService = mock(ISecurityService.class);
        when(polarionServiceConstruction.constructed().get(0).getSecurityService()).thenReturn(securityService);

        diffService = mock(DiffService.class);
        Field diffServiceField = DiffInternalController.class.getDeclaredField("diffService");
        diffServiceField.setAccessible(true);
        diffServiceField.set(controller, diffService);
    }

    @AfterEach
    void tearDown() {
        polarionServiceConstruction.close();
        mockedApp.close();
    }

    @Test
    void getDocumentsDiffThrowsWhenParamsNull() {
        assertThrows(BadRequestException.class, () -> controller.getDocumentsDiff(null));
    }

    @Test
    void getDocumentsDiffThrowsWhenLeftDocumentMissing() {
        DocumentsDiffParams params = new DocumentsDiffParams(null, mock(DocumentIdentifier.class), false, "role", null, null, null);
        assertThrows(BadRequestException.class, () -> controller.getDocumentsDiff(params));
    }

    @Test
    void getDocumentsDiffThrowsWhenRightDocumentMissing() {
        DocumentsDiffParams params = new DocumentsDiffParams(mock(DocumentIdentifier.class), null, false, "role", null, null, null);
        assertThrows(BadRequestException.class, () -> controller.getDocumentsDiff(params));
    }

    @Test
    void getDocumentsDiffThrowsWhenLinkRoleMissingForDifferentDocuments() {
        DocumentIdentifier left = DocumentIdentifier.builder().projectId("p").spaceId("s").name("a").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("p").spaceId("s").name("b").build();
        DocumentsDiffParams params = new DocumentsDiffParams(left, right, false, null, null, null, null);
        assertThrows(BadRequestException.class, () -> controller.getDocumentsDiff(params));
    }

    @Test
    void getDocumentsDiffAllowsMissingLinkRoleWhenSameDocument() {
        DocumentIdentifier left = DocumentIdentifier.builder().projectId("p").spaceId("s").name("doc").revision("r1").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("p").spaceId("s").name("doc").revision("r2").build();
        DocumentsDiffParams params = new DocumentsDiffParams(left, right, false, null, null, null, null);

        DocumentsDiff expected = DocumentsDiff.builder().build();
        when(diffService.getDocumentsDiff(any())).thenReturn(expected);

        assertSame(expected, controller.getDocumentsDiff(params));

        ArgumentCaptor<DocumentsDiffParams> captor = ArgumentCaptor.forClass(DocumentsDiffParams.class);
        verify(diffService).getDocumentsDiff(captor.capture());
        DocumentsDiffParams passed = captor.getValue();
        assertSame(left, passed.getLeftDocument());
        assertSame(right, passed.getRightDocument());
        assertFalse(passed.isBranchedDocuments());
        assertNull(passed.getLinkRole());
    }

    @Test
    void getDocumentsDiffAllowsMissingLinkRoleWhenBranchedDocuments() {
        // Branched documents are paired via the fixed 'branched_from' role, so no explicit linkRole is required
        DocumentIdentifier left = DocumentIdentifier.builder().projectId("pA").spaceId("s").name("a").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("pB").spaceId("s").name("b").build();
        DocumentsDiffParams params = new DocumentsDiffParams(left, right, true, null, null, null, null);

        DocumentsDiff expected = DocumentsDiff.builder().build();
        when(diffService.getDocumentsDiff(any())).thenReturn(expected);

        assertSame(expected, controller.getDocumentsDiff(params));

        ArgumentCaptor<DocumentsDiffParams> captor = ArgumentCaptor.forClass(DocumentsDiffParams.class);
        verify(diffService).getDocumentsDiff(captor.capture());
        DocumentsDiffParams passed = captor.getValue();
        assertSame(left, passed.getLeftDocument());
        assertSame(right, passed.getRightDocument());
        assertTrue(passed.isBranchedDocuments());
        assertNull(passed.getLinkRole());
    }

    @Test
    void getDocumentsDiffPassesValidLinkRoleThrough() {
        DocumentIdentifier left = DocumentIdentifier.builder().projectId("pA").spaceId("s").name("doc").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("pB").spaceId("s").name("doc").build();
        DocumentsDiffParams params = new DocumentsDiffParams(left, right, false, "relates-to", null, null, null);

        DocumentsDiff expected = DocumentsDiff.builder().build();
        when(diffService.getDocumentsDiff(any())).thenReturn(expected);

        assertSame(expected, controller.getDocumentsDiff(params));

        ArgumentCaptor<DocumentsDiffParams> captor = ArgumentCaptor.forClass(DocumentsDiffParams.class);
        verify(diffService).getDocumentsDiff(captor.capture());
        DocumentsDiffParams passed = captor.getValue();
        assertSame(left, passed.getLeftDocument());
        assertSame(right, passed.getRightDocument());
        assertEquals("relates-to", passed.getLinkRole());
    }
    @Test
    void getDocumentsLayoutDiffThrowsWhenParamsNull() {
        assertThrows(BadRequestException.class, () -> controller.getDocumentsLayoutDiff(null));
    }

    @Test
    void getDocumentsLayoutDiffThrowsWhenADocumentIsMissing() {
        DocumentIdentifier document = DocumentIdentifier.builder().projectId("p").spaceId("s").name("doc").build();
        DocumentsLayoutDiffParams withoutLeft = new DocumentsLayoutDiffParams(null, document);
        DocumentsLayoutDiffParams withoutRight = new DocumentsLayoutDiffParams(document, null);

        assertThrows(BadRequestException.class, () -> controller.getDocumentsLayoutDiff(withoutLeft));
        assertThrows(BadRequestException.class, () -> controller.getDocumentsLayoutDiff(withoutRight));
    }

    @Test
    void getDocumentsLayoutDiffDelegatesToDiffService() {
        DocumentIdentifier left = DocumentIdentifier.builder().projectId("pA").spaceId("s").name("a").build();
        DocumentIdentifier right = DocumentIdentifier.builder().projectId("pB").spaceId("s").name("b").build();
        DocumentsLayoutDiff expected = DocumentsLayoutDiff.builder().build();
        when(diffService.getDocumentsLayoutDiff(left, right)).thenReturn(expected);

        assertSame(expected, controller.getDocumentsLayoutDiff(new DocumentsLayoutDiffParams(left, right)));
    }
}
