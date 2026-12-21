package ch.sbb.polarion.extension.diff_tool.settings;

import ch.sbb.polarion.extension.diff_tool.rest.model.settings.FieldsDiffModel;
import ch.sbb.polarion.extension.generic.context.CurrentContextConfig;
import ch.sbb.polarion.extension.generic.context.CurrentContextExtension;
import ch.sbb.polarion.extension.generic.settings.SettingId;
import ch.sbb.polarion.extension.generic.settings.SettingsService;
import ch.sbb.polarion.extension.generic.util.ScopeUtils;
import com.polarion.subterra.base.location.ILocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, CurrentContextExtension.class})
@CurrentContextConfig("diff-tool")
class FieldsDiffSettingsTest {

    @Test
    void defaultListsNoField() {
        SettingsService settingsService = mock(SettingsService.class);

        FieldsDiffModel defaultValues = new FieldsDiffSettings(settingsService).defaultValues();

        assertTrue(defaultValues.getDiffFields().isEmpty());
    }

    @Test
    void loadsStoredSetting() {
        try (MockedStatic<ScopeUtils> mockScopeUtils = mockStatic(ScopeUtils.class)) {
            SettingsService settingsService = mock(SettingsService.class);
            String projectName = "test_project";

            ILocation defaultLocation = mock(ILocation.class);
            when(defaultLocation.append(anyString())).thenReturn(defaultLocation);
            mockScopeUtils.when(() -> ScopeUtils.getContextLocation("")).thenReturn(defaultLocation);

            ILocation projectLocation = mock(ILocation.class);
            when(projectLocation.append(anyString())).thenReturn(projectLocation);
            mockScopeUtils.when(() -> ScopeUtils.getContextLocationByProject(projectName)).thenReturn(projectLocation);
            mockScopeUtils.when(() -> ScopeUtils.getScopeFromProject(projectName)).thenCallRealMethod();
            mockScopeUtils.when(() -> ScopeUtils.getContextLocation("project/test_project/")).thenReturn(projectLocation);

            FieldsDiffModel stored = FieldsDiffModel.builder().diffFields(List.of("approver")).build();
            stored.setBundleTimestamp("custom");
            when(settingsService.read(eq(projectLocation), any())).thenReturn(stored.serialize());
            when(settingsService.getLastRevision(projectLocation)).thenReturn("345");
            when(settingsService.getPersistedSettingFileNames(projectLocation)).thenReturn(List.of("Specs"));

            FieldsDiffModel loaded = new FieldsDiffSettings(settingsService).load(projectName, SettingId.fromName("Specs"));

            assertEquals("custom", loaded.getBundleTimestamp());
            assertEquals(List.of("approver"), loaded.getDiffFields());
        }
    }
}
