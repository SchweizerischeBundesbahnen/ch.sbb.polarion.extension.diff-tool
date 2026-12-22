package ch.sbb.polarion.extension.diff_tool.service.handler.impl;

import ch.sbb.polarion.extension.diff_tool.service.handler.DiffContext;
import ch.sbb.polarion.extension.diff_tool.service.handler.DiffLifecycleHandler;
import ch.sbb.polarion.extension.diff_tool.util.ModificationType;
import com.polarion.alm.server.api.model.wi.linked.LinkedWorkItemRendererImpl;
import com.polarion.alm.server.api.model.wi.linked.ProxyLinkedWorkItem;
import com.polarion.alm.shared.api.transaction.TransactionalExecutor;
import com.polarion.alm.shared.api.transaction.internal.InternalReadOnlyTransaction;
import com.polarion.alm.shared.api.utils.html.HtmlFragmentBuilder;
import com.polarion.alm.shared.api.utils.html.RichTextRenderTarget;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.ILinkedWorkItemStruct;
import com.polarion.alm.tracker.model.IWorkItem;
import com.polarion.core.util.logging.Logger;
import com.polarion.platform.persistence.IEnumOption;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.VisibleForTesting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static ch.sbb.polarion.extension.diff_tool.util.DiffToolUtils.*;
import static ch.sbb.polarion.extension.diff_tool.util.ModificationType.*;
import static com.polarion.alm.tracker.model.IWorkItem.KEY_LINKED_WORK_ITEMS;

/**
 * Provides custom diff logic for 'linkedWorkItems' field.
 */
@NoArgsConstructor
public class LinkedWorkItemsHandler implements DiffLifecycleHandler {
    private static final Logger logger = Logger.getLogger(LinkedWorkItemsHandler.class);

    @Override
    public @NotNull Pair<String, String> preProcess(@NotNull Pair<String, String> initialPair, @NotNull DiffContext context) {
        // skip html comparison just to save resources, we do not need it as we'll render the result by ourselves later
        return isInappropriateCaseForHandler(context) ? initialPair : Pair.of("", "");
    }

    @Override
    public @NotNull String postProcess(@NotNull String diff, @NotNull DiffContext context) {
        if (isInappropriateCaseForHandler(context)) {
            return diff;
        }

        List<String> resultRows = new ArrayList<>();

        IWorkItem workItemA = context.getWorkItemA() == null ? null : context.getWorkItemA().getUnderlyingObject();
        List<ILinkedWorkItemStruct> linksA = getLinks(workItemA, false);
        List<ILinkedWorkItemStruct> linksABack = getLinks(workItemA, true);

        IWorkItem workItemB = context.getWorkItemB() == null ? null : context.getWorkItemB().getUnderlyingObject();
        List<ILinkedWorkItemStruct> linksB = getLinks(workItemB, false);
        List<ILinkedWorkItemStruct> linksBBack = getLinks(workItemB, true);

        List<ILinkRoleOpt> allRoles = collectAllRoles(context, linksA, linksABack, linksB, linksBBack);

        if (workItemA != null && workItemB != null) {
            // first, we attempt to find all items that interlinked or have links to the same work item
            processInterlinkedItems(resultRows, allRoles, linksA, linksB, linksBBack, workItemA, workItemB);

            // next we mark as the same counterparts (items which are linked to the interlinked work items)
            processCounterparts(resultRows, allRoles, linksA, linksB, workItemA, workItemB, context);
        }

        // the rest are links only one work item has
        processOneSidedLinks(resultRows, allRoles, linksA, linksB, workItemA, workItemB, context.reverseStyles());

        return String.join("", resultRows);
    }

    /**
     * Renders the links only one work item has: removed if A has it, added if B has it. So each of the two diffs
     * holds the whole change: the unified view shows one of them, and side by side each leaf hides the other half.
     * ReverseStylesHandler post-processes before this handler and never sees these rows, so the reversed diff
     * swaps them here. Removed rows come first, as in a text diff.
     */
    private void processOneSidedLinks(List<String> resultRows, List<ILinkRoleOpt> allRoles,
                                      List<ILinkedWorkItemStruct> linksA, List<ILinkedWorkItemStruct> linksB,
                                      IWorkItem workItemA, IWorkItem workItemB, boolean reverseStyles) {
        for (ILinkRoleOpt linkRole : allRoles) {
            List<String> rowsA = renderOneSidedLinks(linksA, linkRole, workItemA, reverseStyles ? ADDED : REMOVED);
            List<String> rowsB = renderOneSidedLinks(linksB, linkRole, workItemB, reverseStyles ? REMOVED : ADDED);
            resultRows.addAll(reverseStyles ? rowsB : rowsA);
            resultRows.addAll(reverseStyles ? rowsA : rowsB);
        }
    }

    private List<String> renderOneSidedLinks(List<ILinkedWorkItemStruct> links, ILinkRoleOpt linkRole,
                                             IWorkItem workItem, ModificationType modificationType) {
        return links.stream()
                .filter(link -> Objects.equals(link.getLinkRole(), linkRole))
                .map(link -> markChanged(renderLinkedItem(link, workItem, false), modificationType))
                .toList();
    }

    private List<ILinkRoleOpt> collectAllRoles(DiffContext context, List<ILinkedWorkItemStruct> linksA,
                                               List<ILinkedWorkItemStruct> linksABack, List<ILinkedWorkItemStruct> linksB,
                                               List<ILinkedWorkItemStruct> linksBBack) {
        return Stream.concat(Stream.concat(linksA.stream(), linksABack.stream()), Stream.concat(linksB.stream(), linksBBack.stream()))
                .map(ILinkedWorkItemStruct::getLinkRole)
                .filter(Objects::nonNull)
                .filter(role -> filterRole(role, context))
                .distinct()
                .sorted(Comparator.comparing(IEnumOption::getName, Comparator.nullsLast(String::compareTo)))
                .toList();
    }

    private boolean filterRole(ILinkRoleOpt role, DiffContext context) {
        if (role.getName() == null) {
            logger.warn("Link role '%s' with null name encountered: looks like the link role has been removed from configuration".formatted(role.getId()));
        }
        return context.getWorkItemsDiffModel().getLinkedWorkItemRoles().isEmpty() || context.getWorkItemsDiffModel().getLinkedWorkItemRoles().contains(role.getId());
    }

    private void processInterlinkedItems(List<String> resultRows, List<ILinkRoleOpt> allRoles,
                                         List<ILinkedWorkItemStruct> linksA, List<ILinkedWorkItemStruct> linksB,
                                         List<ILinkedWorkItemStruct> linksBBack, IWorkItem workItemA, IWorkItem workItemB) {
        List<ILinkedWorkItemStruct> toRemove = new ArrayList<>();

        for (ILinkRoleOpt linkRole : allRoles) {
            processDirectLinks(resultRows, toRemove, linksB, linkRole, workItemA, workItemB, false);
            processDirectLinks(resultRows, toRemove, linksBBack, linkRole, workItemA, workItemB, true);
            processMatchingLinks(resultRows, toRemove, linksA, linksB, linkRole, workItemA, workItemB);
        }

        linksA.removeAll(toRemove);
        linksB.removeAll(toRemove);
        // A link from A to B is the back link of B to A, which is already shown above
        linksA.removeIf(link -> sameWorkItem(link, workItemB));
    }

    private void processDirectLinks(List<String> resultRows, List<ILinkedWorkItemStruct> toRemove,
                                    List<ILinkedWorkItemStruct> links, ILinkRoleOpt linkRole,
                                    IWorkItem workItemA, IWorkItem workItemB, boolean backLink) {
        for (ILinkedWorkItemStruct link : links) {
            if (Objects.equals(link.getLinkRole(), linkRole) && sameWorkItem(link, workItemA)) {
                resultRows.add(markChanged(renderLinkedItem(link, workItemB, backLink), NONE));
                toRemove.add(link);
            }
        }
    }

    private void processMatchingLinks(List<String> resultRows, List<ILinkedWorkItemStruct> toRemove,
                                      List<ILinkedWorkItemStruct> linksA, List<ILinkedWorkItemStruct> linksB,
                                      ILinkRoleOpt linkRole, IWorkItem workItemA, IWorkItem workItemB) {
        for (ILinkedWorkItemStruct linkA : linksA) {
            if (!Objects.equals(linkA.getLinkRole(), linkRole)) {
                continue;
            }
            for (ILinkedWorkItemStruct linkB : linksB) {
                if (Objects.equals(linkB.getLinkRole(), linkRole) && sameWorkItem(linkA, linkB.getLinkedItem())) {
                    ModificationType modType = determineModificationType(linkA, linkB, workItemA, workItemB);
                    resultRows.add(markChanged(renderLinkedItem(linkB, workItemB, false), modType));
                    toRemove.add(linkA);
                    toRemove.add(linkB);
                }
            }
        }
    }

    private ModificationType determineModificationType(ILinkedWorkItemStruct linkA, ILinkedWorkItemStruct linkB,
                                                       IWorkItem workItemA, IWorkItem workItemB) {
        // show links as same when it's a link to some 3rd project
        boolean isThirdProjectLink = !sameProjectItems(workItemA, workItemB)
                && !sameProjectItems(workItemA, linkB.getLinkedItem())
                && !sameProjectItems(workItemB, linkB.getLinkedItem());
        // or we compare work items from same project and link leads to the same revision
        boolean isSameRevision = Objects.equals(linkA.getRevision(), linkB.getRevision()) && sameProjectItems(workItemA, workItemB);
        return isThirdProjectLink || isSameRevision ? NONE : MODIFIED;
    }

    private void processCounterparts(List<String> resultRows, List<ILinkRoleOpt> allRoles,
                                     List<ILinkedWorkItemStruct> linksA, List<ILinkedWorkItemStruct> linksB,
                                     IWorkItem workItemA, IWorkItem workItemB, DiffContext context) {
        List<ILinkedWorkItemStruct> toRemove = new ArrayList<>();
        Set<String> oppositeWorkItems = linksA.stream()
                .filter(l -> workItemB.getModule() == null || notFromModule(l.getLinkedItem(), workItemB.getModule()))
                .map(l -> l.getLinkedItem().getId())
                .collect(Collectors.toSet());

        List<ILinkedWorkItemStruct> counterpartsA = new ArrayList<>();

        for (ILinkRoleOpt linkRole : allRoles) {
            for (ILinkedWorkItemStruct link : linksB) {
                if (!Objects.equals(link.getLinkRole(), linkRole) || !sameProjectItems(workItemB, link.getLinkedItem())) {
                    continue;
                }
                List<IWorkItem> pairedWorkItems = context.getPolarionService().getPairedWorkItems(
                        link.getLinkedItem(), workItemA.getProjectId(), context.getPairedWorkItemsLinkRole());
                Set<String> pairedIds = pairedWorkItems.stream().map(IWorkItem::getId).filter(oppositeWorkItems::contains).collect(Collectors.toSet());
                if (!pairedIds.isEmpty()) {
                    resultRows.add(markChanged(renderLinkedItem(link, workItemB, false), NONE));
                    toRemove.add(link);
                    // The link of A to the counterpart is the same link, not a removed one
                    linksA.stream()
                            .filter(linkA -> sameRole(linkA, link) && pairedIds.contains(linkA.getLinkedItem().getId()))
                            .forEach(counterpartsA::add);
                }
            }
        }
        linksB.removeAll(toRemove);
        linksA.removeAll(counterpartsA);
    }

    private boolean sameRole(ILinkedWorkItemStruct linkA, ILinkedWorkItemStruct linkB) {
        return linkA.getLinkRole() != null && linkB.getLinkRole() != null && Objects.equals(linkA.getLinkRole().getId(), linkB.getLinkRole().getId());
    }

    @VisibleForTesting
    String renderLinkedItem(ILinkedWorkItemStruct link, IWorkItem parentWorkItem, boolean backLink) {
        return TransactionalExecutor.executeSafelyInReadOnlyTransaction(trx -> {
            HtmlFragmentBuilder fragmentBuilder = RichTextRenderTarget.EDITOR.selectBuilderTarget(trx.context().createHtmlFragmentBuilderFor());
            InternalReadOnlyTransaction internalReadOnlyTransaction = (InternalReadOnlyTransaction) trx;
            ProxyLinkedWorkItem proxyLinkedWorkItem = new ProxyLinkedWorkItem(link, parentWorkItem, internalReadOnlyTransaction, backLink);
            new LinkedWorkItemRendererImpl(proxyLinkedWorkItem, internalReadOnlyTransaction).withLinksToDocument().htmlTo(fragmentBuilder);
            return fragmentBuilder.toString().replace("white-space: normal", ""); // remove unwanted style
        });
    }

    @VisibleForTesting
    String markChanged(String text, @NotNull ModificationType modificationType) {
        return "<div class=\"diff-lwi-container\"><div class=\"%s diff-lwi\">%s</div></div>".formatted(modificationType.getStyleName(), text);
    }

    @VisibleForTesting
    boolean isInappropriateCaseForHandler(DiffContext context) {
        return context.isPairedWorkItemsDiffer() || !Stream.of(context.getFieldA().getId(), context.getFieldB().getId()).filter(Objects::nonNull).distinct().toList().equals(List.of(KEY_LINKED_WORK_ITEMS));
    }
}
