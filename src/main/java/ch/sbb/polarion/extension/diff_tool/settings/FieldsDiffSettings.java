package ch.sbb.polarion.extension.diff_tool.settings;

import ch.sbb.polarion.extension.diff_tool.rest.model.settings.FieldsDiffModel;
import ch.sbb.polarion.extension.generic.settings.GenericNamedSettings;
import ch.sbb.polarion.extension.generic.settings.SettingsService;
import org.jetbrains.annotations.NotNull;

/**
 * Named configurations of the custom document fields which the "Fields" comparison diffs and merges.
 */
public class FieldsDiffSettings extends GenericNamedSettings<FieldsDiffModel> {
    public static final String FEATURE_NAME = "fields-diff";

    public FieldsDiffSettings() {
        super(FEATURE_NAME);
    }

    public FieldsDiffSettings(SettingsService settingsService) {
        super(FEATURE_NAME, settingsService);
    }

    /**
     * No field is listed: custom fields are project-specific, so the default cannot name any.
     */
    @Override
    public @NotNull FieldsDiffModel defaultValues() {
        return FieldsDiffModel.builder().build();
    }
}
