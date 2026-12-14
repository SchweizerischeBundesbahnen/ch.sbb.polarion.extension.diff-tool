package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "The field entries at one position of a field list of two work item layouts")
public class LayoutFieldPair {

    @Schema(description = "The position in the field list, starting at 0")
    private int position;

    @Schema(description = "The entry of the source (left) layout, null if its list is shorter", implementation = LayoutField.class)
    private LayoutField leftField;

    @Schema(description = "The entry of the target (right) layout, null if its list is shorter", implementation = LayoutField.class)
    private LayoutField rightField;

    @Schema(description = "How the two entries differ", implementation = LayoutDiffStatus.class)
    private LayoutDiffStatus status;
}
