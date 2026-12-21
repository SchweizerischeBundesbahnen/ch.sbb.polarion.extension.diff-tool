package ch.sbb.polarion.extension.diff_tool.service.handler;

import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItem;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPairDiffParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel;
import ch.sbb.polarion.extension.diff_tool.service.PolarionService;
import ch.sbb.polarion.extension.diff_tool.util.WorkItemsDiffModelCachedResource;
import com.polarion.alm.tracker.model.IModule;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;

@Getter
public class DiffContext {
    @Setter
    private WorkItem workItemA;
    @Setter
    private WorkItem.Field fieldA;
    @Setter
    private WorkItem workItemB;
    @Setter
    private WorkItem.Field fieldB;
    private final PolarionService polarionService;
    private String pairedWorkItemsLinkRole;
    private boolean pairedWorkItemsDiffer;
    private final String leftProjectId;
    @Setter
    private WorkItemsDiffModel workItemsDiffModel;

    @Accessors(fluent = true)
    @Getter
    @Setter
    private boolean reverseStyles;

    public DiffContext(@NotNull WorkItem.Field fieldA, @NotNull WorkItem.Field fieldB, @NotNull String leftProjectId, @NotNull PolarionService polarionService) {
        this.fieldA = fieldA;
        this.fieldB = fieldB;

        this.leftProjectId = leftProjectId;
        this.polarionService = polarionService;
    }

    public DiffContext(@NotNull IModule docA, @NotNull IModule docB, @Nullable String contentBlockA, @Nullable String contentBlockB, @NotNull PolarionService polarionService) {
        this.workItemA = WorkItem.builder().module(docA).projectId(docA.getProjectId()).build();
        this.fieldA = WorkItem.Field.builder().id("virtual").value(contentBlockA).html(contentBlockA).build();

        this.workItemB = WorkItem.builder().module(docB).projectId(docB.getProjectId()).build();
        this.fieldB = WorkItem.Field.builder().id("virtual").value(contentBlockB).html(contentBlockB).build();

        this.leftProjectId = docA.getProjectId();
        this.polarionService = polarionService;
    }

    public DiffContext(@Nullable WorkItem workItemA, @Nullable WorkItem workItemB, @NotNull String fieldId,
                       @NotNull WorkItemsPairDiffParams<?> workItemsPairDiffParams, @NotNull PolarionService polarionService) {
        WorkItem.Field stub = WorkItem.Field.builder().html("").build();

        this.workItemA = workItemA;
        this.fieldA = Optional.ofNullable(workItemA).map(w -> Objects.requireNonNullElse(w.getField(fieldId), stub)).orElse(stub);

        this.workItemB = workItemB;
        this.fieldB = Optional.ofNullable(workItemB).map(w -> Objects.requireNonNullElse(w.getField(fieldId), stub)).orElse(stub);

        this.polarionService = polarionService;

        this.pairedWorkItemsLinkRole = workItemsPairDiffParams.getPairedWorkItemsLinkRole();
        this.pairedWorkItemsDiffer = workItemsPairDiffParams.isPairedWorkItemsDiffer();

        leftProjectId = workItemsPairDiffParams.getLeftProjectId();
        workItemsDiffModel = WorkItemsDiffModelCachedResource.get(workItemsPairDiffParams.getLeftProjectId(), workItemsPairDiffParams.getConfigName(), workItemsPairDiffParams.getConfigCacheBucketId());
    }

    public void addIssue(String issue) {
        fieldA.addIssue(issue);
        fieldB.addIssue(issue);
    }

    public boolean isFieldsDiff() {
        return pairedWorkItemsLinkRole == null;
    }
}
