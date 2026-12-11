package ch.sbb.polarion.extension.diff_tool.rest.model.diff;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Represents a pair of documents content anchors for diffing/merging content blocks which potentially linked to them")
public class DocumentContentAnchorsPair {

    @Schema(description = "The left content anchor in the pair", implementation = DocumentContentAnchor.class)
    private DocumentContentAnchor leftAnchor;

    @Schema(description = "The right content anchor in the pair", implementation = DocumentContentAnchor.class)
    private DocumentContentAnchor rightAnchor;

    @Builder.Default
    @ArraySchema(arraySchema = @Schema(description = "Blocks of the content region above the anchors which differ"), schema = @Schema(implementation = ContentBlockDiff.class))
    private List<ContentBlockDiff> blocksAbove = new ArrayList<>();

    @Builder.Default
    @ArraySchema(arraySchema = @Schema(description = "Blocks of the content region below the anchors which differ"), schema = @Schema(implementation = ContentBlockDiff.class))
    private List<ContentBlockDiff> blocksBelow = new ArrayList<>();

    public DocumentContentAnchorsPair(DocumentContentAnchor leftAnchor, DocumentContentAnchor rightAnchor) {
        this(leftAnchor, rightAnchor, new ArrayList<>(), new ArrayList<>());
    }

    public List<ContentBlockDiff> getBlocks(@NotNull DocumentContentAnchor.ContentPosition contentPosition) {
        return switch (contentPosition) {
            case ABOVE -> blocksAbove;
            case BELOW -> blocksBelow;
        };
    }

    public void setBlocks(@NotNull DocumentContentAnchor.ContentPosition contentPosition, @NotNull List<ContentBlockDiff> blocks) {
        switch (contentPosition) {
            case ABOVE -> blocksAbove = blocks;
            case BELOW -> blocksBelow = blocks;
        }
    }
}
