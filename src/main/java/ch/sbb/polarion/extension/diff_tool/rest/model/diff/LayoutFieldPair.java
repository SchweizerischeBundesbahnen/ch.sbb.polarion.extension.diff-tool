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
@Schema(description = "One row of a field list of two work item layouts. A moved field has two rows: where the source has it and where the target has it")
public class LayoutFieldPair {

    @Schema(description = "Identifies the difference within the layout, e.g. 'fieldsAtEnd/status'. Both rows of a moved field have the same key")
    private String key;

    @Schema(description = "Where the source (left) layout has the field, starting at 0; null if it does not have it. "
            + "For the target row of a field moved from another list, the position in that list (see movedGroup)")
    private Integer leftPosition;

    @Schema(description = "Where the target (right) layout has the field, starting at 0; null if it does not have it. "
            + "For the source row of a field moved to another list, the position in that list (see movedGroup)")
    private Integer rightPosition;

    @Schema(description = "The entry of the source (left) layout on this row, null if the row is empty on that side", implementation = LayoutField.class)
    private LayoutField leftField;

    @Schema(description = "The entry of the target (right) layout on this row, null if the row is empty on that side", implementation = LayoutField.class)
    private LayoutField rightField;

    @Schema(description = "How the field differs", implementation = LayoutDiffStatus.class)
    private LayoutDiffStatus status;

    @Schema(description = "For a field moved between 'fieldsAtStart' and 'fieldsAtEnd': the list the other row of the move is in")
    private String movedGroup;

    @Schema(description = "Indicates that the entries of the two layouts render differently; for a moved field, besides its place")
    private boolean modified;
}
