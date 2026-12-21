package ch.sbb.polarion.extension.diff_tool.rest.model.settings;

import ch.sbb.polarion.extension.generic.settings.SettingsModel;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Which custom fields of two documents the "Fields" comparison diffs and merges.
 * The list is a whitelist: a field which is not listed takes no part.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString
@EqualsAndHashCode(callSuper = false)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FieldsDiffModel extends SettingsModel {
    private static final String DIFF_FIELDS = "DIFF FIELDS";

    @Builder.Default
    private List<String> diffFields = new ArrayList<>();

    /**
     * Keeps the IDs of the given fields which this configuration lists, in their given order.
     */
    public @NotNull List<String> filterFields(@NotNull Collection<String> fieldIds) {
        return fieldIds.stream().filter(diffFields::contains).toList();
    }

    @Override
    protected String serializeModelData() {
        return serializeEntry(DIFF_FIELDS, diffFields);
    }

    @Override
    protected void deserializeModelData(String serializedString) {
        diffFields = new ArrayList<>(deserializeListEntry(DIFF_FIELDS, serializedString, String.class));
    }
}
