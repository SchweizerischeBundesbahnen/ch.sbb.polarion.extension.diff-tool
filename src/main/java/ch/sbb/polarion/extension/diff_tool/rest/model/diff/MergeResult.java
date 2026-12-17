package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import ch.sbb.polarion.extension.diff_tool.report.MergeReport;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Result of a merge operation")
public class MergeResult {

    @Schema(description = "Indicates whether the merge operation was successful")
    private boolean success;

    @Schema(description = "Indicates whether the target module has structural changes")
    private boolean targetModuleHasStructuralChanges;

    @Schema(description = "Indicates whether the source module was changed since the diff, so the selected content blocks cannot be found again")
    private boolean sourceModuleHasStructuralChanges;

    @Schema(description = "Indicates whether the merge was not authorized")
    private boolean mergeNotAuthorized;

    @Schema(description = "Indicates whether the current user may not change the target document in the way the merge needs, according to the permissions of Polarion")
    private boolean targetModuleNotModifiable;

    @Schema(description = "Merge report with detailed information about the merge operation", implementation = MergeReport.class)
    private MergeReport mergeReport;

    @Schema(description = "Summary of a chapter merge operation, set only by the chapter merge", implementation = ChapterMergeInfo.class)
    private ChapterMergeInfo chapterMergeInfo;
}
