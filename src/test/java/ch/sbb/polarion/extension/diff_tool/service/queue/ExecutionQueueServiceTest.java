package ch.sbb.polarion.extension.diff_tool.service.queue;

import ch.sbb.polarion.extension.diff_tool.rest.model.queue.Feature;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.ExecutionQueueModel;
import ch.sbb.polarion.extension.diff_tool.settings.ExecutionQueueSettings;
import com.polarion.platform.security.ISecurityService;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class ExecutionQueueServiceTest {

    @Test
    void testFeatureMissingFromSavedSettingsRunsDirectly() {
        // Settings saved before DIFF_DOCUMENTS_LAYOUT existed have no worker for it
        ExecutionQueueModel model = new ExecutionQueueModel();
        model.getWorkers().put(Feature.DIFF_DOCUMENTS, 1);
        for (int i = 1; i <= ExecutionQueueService.WORKERS_COUNT; i++) {
            model.getThreads().put(i, 1);
        }
        ISecurityService securityService = mock(ISecurityService.class);
        FeatureExecutionTask<String> task = new FeatureExecutionTask<>(Feature.DIFF_DOCUMENTS_LAYOUT, () -> "done", securityService);

        try (MockedStatic<ExecutionQueueSettings> mockStaticSettings = mockStatic(ExecutionQueueSettings.class)) {
            mockStaticSettings.when(ExecutionQueueSettings::readAsSystemUser).thenReturn(model);
            ExecutionQueueService service = new ExecutionQueueService();

            assertEquals("done", service.executeAndWait(task));
        }
    }
}
