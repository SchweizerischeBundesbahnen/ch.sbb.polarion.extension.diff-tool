package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LinkRoleDirection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.MergeDirection;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItem;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.WorkItemsDiffModel;
import com.polarion.alm.shared.api.model.document.DocumentReference;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.IWorkItem;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

@Accessors(chain = true)
public final class DocumentsMergeContext extends SettingsAwareMergeContext implements IPreserveCommentsContext, ICopyModuleAttachmentsContext {
    final DocumentIdentifier leftDocumentIdentifier;
    final DocumentIdentifier rightDocumentIdentifier;
    final IModule leftModule;
    final IModule rightModule;
    final DocumentReference leftDocumentReference;
    final DocumentReference rightDocumentReference;
    final ILinkRoleOpt linkRoleObject;
    final List<AffectedModule> affectedModules = new ArrayList<>();
    @Getter
    @Setter
    boolean allowReferencedWorkItemMerge;
    @Setter
    boolean preserveComments;
    @Setter
    boolean copyMissingDocumentAttachments;

    @SuppressWarnings("java:S107")
    public DocumentsMergeContext(@NotNull PolarionService polarionService, @NotNull DocumentIdentifier leftDocumentIdentifier, @NotNull DocumentIdentifier rightDocumentIdentifier,
                                 @NotNull MergeDirection direction, @NotNull String linkRole, @NotNull LinkRoleDirection linkRoleDirection,
                                 @NotNull WorkItemsDiffModel workItemsDiffModel, boolean updateAttachmentReferences) {
        super(direction, linkRole, linkRoleDirection, workItemsDiffModel, updateAttachmentReferences);
        this.leftDocumentIdentifier = leftDocumentIdentifier;
        this.rightDocumentIdentifier = rightDocumentIdentifier;

        leftModule = polarionService.getModule(leftDocumentIdentifier);
        rightModule = polarionService.getModule(rightDocumentIdentifier);

        linkRoleObject = polarionService.getLinkRoleById(linkRole, getTargetModule().getProject());
        // Link role isn't required when comparing different revisions of the same document, but in other cases it's required, and we throw an exception here if it's missed
        if (linkRoleObject == null && !leftDocumentIdentifier.pointsToSameDocumentAs(rightDocumentIdentifier)) {
            throw new IllegalArgumentException(String.format("No link role could be found by ID '%s'", linkRole));
        }

        leftDocumentReference = DocumentReference.fromModuleLocation(leftDocumentIdentifier.getProjectId(), leftModule.getModuleLocation().getLocationPath(),
                leftDocumentIdentifier.getRevision() == null ? leftModule.getLastRevision() : leftDocumentIdentifier.getRevision());
        rightDocumentReference = DocumentReference.fromModuleLocation(rightDocumentIdentifier.getProjectId(), rightModule.getModuleLocation().getLocationPath(),
                rightDocumentIdentifier.getRevision() == null ? rightModule.getLastRevision() : rightDocumentIdentifier.getRevision());
    }

    public void addAffectedModule(@NotNull AffectedModule affectedModule) {
        affectedModules.add(affectedModule);
    }

    public List<AffectedModule> getAffectedModules() {
        return Collections.unmodifiableList(affectedModules);
    }

    @Override
    public boolean isPreserveComments() {
        return preserveComments;
    }

    @Override
    public boolean isCopyMissingDocumentAttachments() {
        return copyMissingDocumentAttachments;
    }

    public IModule getSourceModule() {
        return direction == MergeDirection.LEFT_TO_RIGHT ? leftModule : rightModule;
    }

    public IModule getTargetModule() {
        return direction == MergeDirection.LEFT_TO_RIGHT ? rightModule : leftModule;
    }

    public DocumentIdentifier getTargetDocumentIdentifier() {
        return direction == MergeDirection.LEFT_TO_RIGHT ? rightDocumentIdentifier : leftDocumentIdentifier;
    }

    public DocumentReference getSourceDocumentReference() {
        return direction == MergeDirection.LEFT_TO_RIGHT ? leftDocumentReference : rightDocumentReference;
    }

    public DocumentReference getTargetDocumentReference() {
        return direction == MergeDirection.LEFT_TO_RIGHT ? rightDocumentReference : leftDocumentReference;
    }


    public void bindCounterpartItem(WorkItemsPair pairWithMissingCounterpart, WorkItem newCounterpartItem) {
        if (pairWithMissingCounterpart.getLeftWorkItem() == null) {
            pairWithMissingCounterpart.setLeftWorkItem(newCounterpartItem);
        } else {
            pairWithMissingCounterpart.setRightWorkItem(newCounterpartItem);
        }
    }

    public boolean parentsPaired(@NotNull IModule.IStructureNode sourceNode, @NotNull IModule.IStructureNode targetNode) {
        return (sourceNode.getParent() == null && targetNode.getParent() == null)
                || linked(sourceNode.getParent().getWorkItem(), targetNode.getParent().getWorkItem());
    }

    public IWorkItem getPairedWorkItem(@NotNull IWorkItem workItem, @NotNull IModule oppositeDocument) {
        for (IWorkItem oppositeWorkItem : oppositeDocument.getAllWorkItems()) {
            if (linked(workItem, oppositeWorkItem)) {
                return oppositeWorkItem;
            }
        }
        return null;
    }

    private boolean linked(IWorkItem workItemA, IWorkItem workItemB) {
        if (workItemA == null || workItemB == null) {
            return false;
        }
        AtomicBoolean linked = new AtomicBoolean(false);
        Stream.concat(workItemA.getLinkedWorkItemsStructsDirect().stream(), workItemA.getLinkedWorkItemsStructsBack().stream()).forEach(linkedWorkItemStruct -> {
            if (Objects.equals(linkedWorkItemStruct.getLinkedItem().getId(), workItemB.getId())
                    && Objects.equals(linkRole, linkedWorkItemStruct.getLinkRole().getId())) {
                linked.set(true);
            }
        });
        return linked.get();
    }

    public boolean isAllowedReferencedWorkItemMerge() {
        return Boolean.TRUE.equals(allowReferencedWorkItemMerge);
    }

    @Builder
    @Getter
    public static class AffectedModule {
        @NotNull private final IModule module;
        @NotNull private final IWorkItem workItem;
        @NotNull private final IModule.IStructureNode parentNode;
        private final int destinationIndex;
    }
}
