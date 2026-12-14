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
@Schema(description = "A single value of two work item layouts, e.g. their layouter")
public class LayoutValuePair {

    @Schema(description = "The value of the source (left) layout, null if there is no such layout")
    private String left;

    @Schema(description = "The value of the target (right) layout, null if there is no such layout")
    private String right;

    @Schema(description = "How the two values differ", implementation = LayoutDiffStatus.class)
    private LayoutDiffStatus status;
}
