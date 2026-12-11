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
@Schema(description = "Diff of one block of a content region: a run of document text, or one wiki block")
public class ContentBlockDiff {

    public enum Kind {
        TEXT, WIKI
    }

    @Schema(description = "Position of the block among the paired blocks of its content region. A merge names the block by it")
    private int index;

    @Schema(description = "Kind of the block", implementation = Kind.class)
    private Kind kind;

    @Schema(description = "Diff of the block in the left document, empty if the block is only in the right document")
    private String leftDiff;

    @Schema(description = "Diff of the block in the right document, empty if the block is only in the left document")
    private String rightDiff;
}
