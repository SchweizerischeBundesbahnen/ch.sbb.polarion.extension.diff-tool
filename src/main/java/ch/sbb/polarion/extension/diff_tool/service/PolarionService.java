package ch.sbb.polarion.extension.diff_tool.service;

import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.WorkItemAttachmentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DiffField;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentField;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentRevision;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemField;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemStatus;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemsPair;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.AuthorizationModel;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.FieldsDiffModel;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.LinkRole;
import ch.sbb.polarion.extension.diff_tool.service.handler.impl.LinksHandler;
import ch.sbb.polarion.extension.diff_tool.settings.AuthorizationSettings;
import ch.sbb.polarion.extension.diff_tool.settings.FieldsDiffSettings;
import ch.sbb.polarion.extension.diff_tool.util.DocumentWorkItemsCache;
import ch.sbb.polarion.extension.diff_tool.util.RequestContextUtil;
import ch.sbb.polarion.extension.generic.settings.NamedSettings;
import ch.sbb.polarion.extension.generic.settings.NamedSettingsRegistry;
import ch.sbb.polarion.extension.generic.settings.SettingId;
import ch.sbb.polarion.extension.generic.util.EnumUtils;
import ch.sbb.polarion.extension.generic.util.ScopeUtils;
import com.polarion.alm.projects.IProjectService;
import com.polarion.alm.projects.model.IFolder;
import com.polarion.alm.projects.model.IProject;
import com.polarion.alm.projects.model.IUniqueObject;
import com.polarion.alm.server.api.model.document.ProxyDocument;
import com.polarion.alm.server.rt.parts.Renderer;
import com.polarion.alm.shared.api.model.ModelObjectReference;
import com.polarion.alm.shared.api.model.document.DocumentReference;
import com.polarion.alm.shared.api.model.wi.WorkItemReference;
import com.polarion.alm.shared.api.transaction.TransactionalExecutor;
import com.polarion.alm.shared.api.transaction.internal.InternalReadOnlyTransaction;
import com.polarion.alm.shared.api.utils.html.HtmlFragmentBuilder;
import com.polarion.alm.shared.api.utils.html.RichTextRenderTarget;
import com.polarion.alm.shared.dle.document.DocumentRenderer;
import com.polarion.alm.shared.dle.document.DocumentRendererParameters;
import com.polarion.alm.shared.dle.document.WorkItemFieldReference;
import com.polarion.alm.shared.rt.RichTextRenderingContext;
import com.polarion.alm.shared.rt.parts.FieldRichTextRenderer;
import com.polarion.alm.tracker.ITrackerService;
import com.polarion.alm.tracker.internal.baseline.BaseObjectBaselinesSearch;
import com.polarion.alm.tracker.model.IAttachment;
import com.polarion.alm.tracker.model.IBaseline;
import com.polarion.alm.tracker.model.ILinkRoleOpt;
import com.polarion.alm.tracker.model.IModule;
import com.polarion.alm.tracker.model.IStatusOpt;
import com.polarion.alm.tracker.model.ITrackerProject;
import com.polarion.alm.tracker.model.ITypeOpt;
import com.polarion.alm.tracker.model.IWorkItem;
import com.polarion.alm.tracker.model.IWorkflowObject;
import com.polarion.alm.tracker.model.ipi.IInternalBaselinesManager;
import com.polarion.alm.ui.shared.FieldRenderType;
import com.polarion.core.util.StringUtils;
import com.polarion.core.util.logging.Logger;
import com.polarion.platform.IPlatformService;
import com.polarion.platform.security.AdministrationPermission;
import com.polarion.platform.persistence.ICustomFieldsService;
import com.polarion.platform.persistence.model.IPObject;
import com.polarion.platform.persistence.model.IPObjectList;
import com.polarion.platform.persistence.model.IPrototype;
import com.polarion.platform.security.ISecurityService;
import com.polarion.platform.service.repository.IRepositoryService;
import com.polarion.subterra.base.data.identification.IContextId;
import com.polarion.subterra.base.data.model.ICustomField;
import com.polarion.subterra.base.location.Location;
import lombok.Getter;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.security.auth.Subject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static ch.sbb.polarion.extension.diff_tool.service.handler.impl.LinksHandler.DATA_REVISION_PATTERN;
import static ch.sbb.polarion.extension.diff_tool.service.handler.impl.LinksHandler.DATA_SCOPE_PATTERN;

@SuppressWarnings("squid:S2176") // class named same as parent intentionally
public class PolarionService extends ch.sbb.polarion.extension.generic.service.PolarionService {

    private static final Logger logger = Logger.getLogger(PolarionService.class);
    static final Predicate<WorkItemField> deletableFieldsFilter = field -> !field.isReadOnly();
    private static final Set<String> fieldsNotToCleanUp = new HashSet<>(Arrays.asList(
            IUniqueObject.KEY_PROJECT,
            IWorkItem.KEY_MODULE,
            IWorkflowObject.KEY_TYPE,
            IWorkItem.KEY_OUTLINE_NUMBER,
            IWorkItem.KEY_RESOLUTION
    ));

    /** The attributes of a work item link which a rewritten link gets anew, and the spaces they leave behind. */
    private static final Pattern DATA_SCOPE_ATTRIBUTE = Pattern.compile("data-scope=\"[^\"]+?\"");
    private static final Pattern DATA_REVISION_ATTRIBUTE = Pattern.compile("data-revision=\"[^\"]+?\"");
    private static final Pattern DATA_ITEM_ID_ATTRIBUTE = Pattern.compile("data-item-id=\"[^\"]+?\"");
    private static final Pattern REPEATED_SPACES = Pattern.compile("( )+");

    @Getter
    private final DocumentWorkItemsCache documentWorkItemsCache = DocumentWorkItemsCache.getInstance();

    public PolarionService() {
        super();
    }

    public PolarionService(ITrackerService trackerService, IProjectService projectService, ISecurityService securityService, IPlatformService platformService, IRepositoryService repositoryService) {
        super(trackerService, projectService, securityService, platformService, repositoryService);
    }

    @NotNull
    public List<IProject> getProjects() {
        return getProjectService().searchProjects("", "name").stream()
                .filter(project -> project.can().read())
                .toList();
    }

    @NotNull
    public List<IFolder> getSpaces(@NotNull String projectId) {
        return getTrackerService().getFolderManager().getFolders(projectId).stream()
                .filter(folder -> folder.can().read())
                .toList();
    }

    /**
     * The title of a space, its ID when it has none or cannot be read.
     */
    @NotNull
    public String getSpaceTitle(@NotNull String projectId, @NotNull String spaceId) {
        try {
            String title = getTrackerService().getFolderManager().getFolder(projectId, spaceId).getTitleOrName();
            return StringUtils.isEmptyTrimmed(title) ? spaceId : title;
        } catch (RuntimeException e) {
            logger.warn("Could not read the title of space " + projectId + "/" + spaceId, e);
            return spaceId;
        }
    }

    @NotNull
    public List<IModule> getDocuments(@NotNull String projectId, @NotNull String spaceId) {
        return getTrackerService().getModuleManager().getModules(getProject(projectId), Location.getLocation(spaceId)).stream()
                .filter(module -> module.can().read())
                .toList();
    }

    public List<DocumentRevision> getDocumentRevisions(IModule module) {

        IInternalBaselinesManager baselinesManager = (IInternalBaselinesManager) getTrackerService().getTrackerProject(module.getProject().getId()).getBaselinesManager();
        IPObjectList<IBaseline> projectBaselines = baselinesManager.getBaselines();
        // taken from 'BaselinesManager.getBaselines(@NotNull IPObject baseObject)' but 'includeProjectBaselines' set to 'false'
        IPObjectList<IBaseline> moduleBaselines = new BaseObjectBaselinesSearch(module, baselinesManager).includeProjectBaselines(false).resolve(true).execute();

        return ((com.polarion.alm.tracker.internal.model.module.Module) module).getObjectHistory().getItems().stream()
                .map(h -> DocumentRevision.builder()
                        .name(h.getRevision().getName())
                        .baselineName(getRevisionBaselineName(h.getRevision().getName(), projectBaselines, moduleBaselines))
                        .build())
                .sorted().toList();
    }

    private String getRevisionBaselineName(String revision, IPObjectList<IBaseline> projectBaselines, IPObjectList<IBaseline> moduleBaselines) {
        StringBuilder baselineNameBuilder = new StringBuilder();

        projectBaselines.stream().filter(b -> b.getBaseRevision().equals(revision)).findFirst()
                .ifPresent(projectBaseline -> baselineNameBuilder.append("pb. ").append(projectBaseline.getName()));

        moduleBaselines.stream().filter(b -> b.getBaseRevision().equals(revision)).findFirst()
                .ifPresent(moduleBaseline -> baselineNameBuilder.append(baselineNameBuilder.isEmpty() ? "" : " | ").append("db. ").append(moduleBaseline.getName()));

        return baselineNameBuilder.toString();
    }

    /**
     * Used in cases when we need current module revision explicitly set (otherwise looks like revision is null for HEAD revision items)
     */
    public @NotNull IModule getDocumentWithFilledRevision(@NotNull String projectId, @NotNull String spaceId, @NotNull String documentName, @Nullable String revision) {
        IModule module = super.getModule(projectId, spaceId, documentName, revision);
        return (revision == null || module.getRevision() != null) ? module : getModule(projectId, spaceId, documentName, getDocumentRevisions(module).get(0).getName());
    }

    List<WorkItemField> getDeletableFields(@NotNull IWorkItem workItem, @NotNull IContextId projectContextId, @NotNull List<WorkItemField> standardFieldsDeletable) {
        List<WorkItemField> deletableFields = new ArrayList<>(standardFieldsDeletable);
        if (workItem.getType() != null) {
            deletableFields.addAll(getCustomFields(projectContextId, workItem.getType()).stream().filter(deletableFieldsFilter).toList());
        }
        return deletableFields;
    }

    boolean isFieldToCleanUp(List<DiffField> allowedFields, WorkItemField fieldToCheck, @Nullable ITypeOpt workItemType) {
        if (fieldsNotToCleanUp.contains(fieldToCheck.getKey())) {
            return false; // Certain fields should never be cleaned up, eg. project, module, outline number etc.
        }
        for (DiffField allowedField : allowedFields) {
            if ((allowedField.getWiTypeId() == null || (workItemType != null && workItemType.getId().equals(allowedField.getWiTypeId())))
                    && (fieldToCheck.getKey().equals(allowedField.getKey()))) {
                return false; // If field is configured to be copied then it shouldn't be cleaned up
            }
        }
        return true;
    }

    @NotNull
    public Collection<ILinkRoleOpt> getLinkRoles(@NotNull String projectId) {
        Set<ILinkRoleOpt> linkRoles = new LinkedHashSet<>();

        ITrackerProject trackerProject = getTrackerProject(projectId);
        List<ITypeOpt> wiTypes = trackerProject.getWorkItemTypeEnum().getAllOptions();
        for (ITypeOpt wiType : wiTypes) {
            Collection<ILinkRoleOpt> roles = trackerProject.getWorkItemLinkRoleEnum().getAvailableOptions(wiType.getId());
            linkRoles.addAll(roles);
        }

        return linkRoles;
    }

    public ILinkRoleOpt getLinkRoleById(@NotNull String linkRoleId, @NotNull ITrackerProject trackerProject) {
        List<ITypeOpt> wiTypes = trackerProject.getWorkItemTypeEnum().getAllOptions();
        for (ITypeOpt wiType : wiTypes) {
            Collection<ILinkRoleOpt> linkRoles = trackerProject.getWorkItemLinkRoleEnum().getAvailableOptions(wiType.getId());

            Optional<ILinkRoleOpt> matchedRole = linkRoles.stream().filter(linkRole -> linkRole.getId().equals(linkRoleId)).findFirst();
            if (matchedRole.isPresent()) {
                return matchedRole.get();
            }
        }
        return null;
    }

    @NotNull
    @SuppressWarnings("unchecked")
    public Collection<WorkItemStatus> getWorkItemStatuses(@NotNull String projectId) {
        Set<WorkItemStatus> statuses = new LinkedHashSet<>();

        ITrackerProject trackerProject = getTrackerProject(projectId);

        // Take first general statuses, i.e. not associated with any WorkItem type
        trackerProject.getStatusEnum().getAvailableOptions(null).forEach(status -> {
            if (status instanceof IStatusOpt statusOpt) {
                statuses.add(getWorkItemStatus(statusOpt, null));
            }
        });

        List<ITypeOpt> wiTypes = trackerProject.getWorkItemTypeEnum().getAllOptions();
        for (ITypeOpt wiType : wiTypes) {
            // All complex logic of adding statuses below are only needed for better usability on UI - to distinguish statuses with the same name but different IDs,
            // under the hood only status IDs are used later in diffing logic
            trackerProject.getStatusEnum().getAvailableOptions(wiType.getId()).forEach(status -> {
                if (status instanceof IStatusOpt statusOpt) {
                    addWorkItemStatus(statusOpt, wiType, statuses);
                }
            });
        }

        return statuses.stream().sorted(Comparator.comparing(WorkItemStatus::getName)).toList();
    }

    private void addWorkItemStatus(@NotNull IStatusOpt statusToAdd, @NotNull ITypeOpt wiType, @NotNull Set<WorkItemStatus> allStatuses) {
        WorkItemStatus statusFullDuplicate = findStatusByNameAndId(allStatuses, statusToAdd);
        if (statusFullDuplicate != null) { // If there's already status with the same ID and name - skip it
            return;
        }

        WorkItemStatus statusDuplicateByName = findStatusByName(allStatuses, statusToAdd);
        if (statusDuplicateByName != null) {
            // Add status as WorkItem specific status if it's not exact match with already added, but its name clashes with any of already added
            if (!Objects.equals(statusDuplicateByName.getId(), statusToAdd.getId())) {
                allStatuses.add(getWorkItemStatus(statusToAdd, wiType));
            }
        } else {
            // ...otherwise add status as general one (not WorkItem specific)
            allStatuses.add(getWorkItemStatus(statusToAdd, null));
        }
    }

    private WorkItemStatus findStatusByName(@NotNull Set<WorkItemStatus> statuses, @NotNull IStatusOpt statusOpt) {
        return statuses.stream()
                .filter(status -> status.getName().equals(statusOpt.getName()))
                .findFirst()
                .orElse(null);
    }

    private WorkItemStatus findStatusByNameAndId(@NotNull Set<WorkItemStatus> statuses, @NotNull IStatusOpt statusOpt) {
        return statuses.stream()
                .filter(status -> status.getName().equals(statusOpt.getName()) && status.getId().equals(statusOpt.getId()))
                .findFirst()
                .orElse(null);
    }

    private WorkItemStatus getWorkItemStatus(@NotNull IStatusOpt statusOpt, @Nullable ITypeOpt wiTypeOpt) {
        return WorkItemStatus.builder()
                .id(statusOpt.getId())
                .name(statusOpt.getName())
                .wiTypeId(wiTypeOpt != null ? wiTypeOpt.getId() : null)
                .wiTypeName(wiTypeOpt != null ? wiTypeOpt.getName() : null)
                .iconUrl(EnumUtils.getIconUrl(statusOpt))
                .build();
    }

    @NotNull
    public Collection<LinkRole> getHyperlinkRoles(@NotNull String projectId) {
        Set<LinkRole> roles = new LinkedHashSet<>();
        ITrackerProject trackerProject = getTrackerProject(projectId);
        for (ITypeOpt wiType : trackerProject.getWorkItemTypeEnum().getAllOptions()) {
            roles.addAll(trackerProject.getHyperlinkRoleEnum()
                    .getAvailableOptions(wiType.getId()).stream()
                    .map(e -> new LinkRole(e.getId(), e.getName(), wiType.getId(), wiType.getName())).toList());
        }
        return roles;
    }

    @NotNull
    public Collection<LinkRole> getLinkedWorkItemRoles(@NotNull String projectId) {
        ITrackerProject trackerProject = getTrackerProject(projectId);
        return trackerProject.getWorkItemLinkRoleEnum()
                .getAllOptions().stream()
                .map(e -> LinkRole.builder().id(e.getId()).name(e.getName()).build()).toList();
    }

    public List<WorkItemsPair> getPairedWorkItems(@NotNull IModule leftDocument, @NotNull IModule rightDocument, boolean branchedDocuments, @Nullable ILinkRoleOpt linkRole, @NotNull List<String> statusesToIgnore) {
        CalculatePairsContext context = new CalculatePairsContext(leftDocument, rightDocument, branchedDocuments, linkRole, statusesToIgnore);

        Set<Pair<IWorkItem, IWorkItem>> pairsSet = leftDocument.getAllWorkItems().stream()
                .map(workItem -> selectOutlinePairedWorkItems(workItem, false, context))
                .flatMap(Set::stream)
                .collect(Collectors.toSet());

        Set<Pair<IWorkItem, IWorkItem>> inversePairsSet = rightDocument.getAllWorkItems().stream()
                .map(workItem -> selectOutlinePairedWorkItems(workItem, true, context))
                .flatMap(Set::stream)
                .collect(Collectors.toSet());

        // Then we put those pairs from inverse set which have not empty left part to direct set
        inversePairsSet.stream().filter(pair -> pair.getLeft() != null).forEach(pairsSet::add);

        // When we have full collections of all pairs which left WorkItem is not empty - sort it by outline number of left WorkItem
        List<Pair<IWorkItem, IWorkItem>> pairs = new ArrayList<>(pairsSet);
        pairs.sort(Comparator.comparing(o -> context.getOutlineNumber(o.getLeft(), true), context.getOutlineNumberComparator()));

        // Then iterate over reversed pairs which left WorkItem is null and insert it into right position according to right WorkItems sequence
        inversePairsSet.stream().filter(pair -> pair.getLeft() == null).forEach(pair -> pairs.add(getIndex(pair, pairs, context), pair));

        // Sometimes extra 'orphan' pairs (who has empty left/right part) may occur
        // (e.g. the resulting set may contain pair {EL-1,null} even though {EL-1,EL-2} exists too),
        // so we have to check & remove that kind of data.
        List<Pair<IWorkItem, IWorkItem>> orphansToRemove = pairs.stream()
                .filter(pair -> (pair.getLeft() == null && pairs.stream().anyMatch(p -> p.getLeft() != null && Objects.equals(p.getRight(), pair.getRight()))) ||
                        (pair.getRight() == null && pairs.stream().anyMatch(p -> p.getRight() != null && Objects.equals(p.getLeft(), pair.getLeft()))))
                .toList();

        orphansToRemove.forEach(pairs::remove);

        return pairs.stream().map(pair -> WorkItemsPair.of(pair, context)).toList();
    }

    /**
     * Matches paragraphs (headers - work items whose outline number contains no "-") of two branched documents by their title.
     * Branched documents have no explicit link between their paragraphs, so {@link #getPairedWorkItems} leaves them unpaired;
     * this method is used additionally (e.g. for content diffing) to pair them up.
     * Matching is done sequentially in outline number order: each left paragraph claims the first still-unmatched right paragraph
     * with an equal title. Right paragraphs which match nothing (sections added in the branch) are returned as {@code {null, right}}.
     */
    List<WorkItemsPair> getPairedParagraphs(@NotNull IModule leftDocument, @NotNull IModule rightDocument) {
        CalculatePairsContext context = new CalculatePairsContext(leftDocument, rightDocument, null, Collections.emptyList());

        List<IWorkItem> leftParagraphs = collectParagraphs(leftDocument, true, context);
        List<IWorkItem> rightParagraphs = collectParagraphs(rightDocument, false, context);

        List<WorkItemsPair> result = new ArrayList<>();
        Set<IWorkItem> consumedRightParagraphs = new HashSet<>();
        for (IWorkItem leftParagraph : leftParagraphs) {
            IWorkItem match = rightParagraphs.stream()
                    .filter(right -> !consumedRightParagraphs.contains(right) && Objects.equals(right.getTitle(), leftParagraph.getTitle()))
                    .findFirst().orElse(null);
            if (match != null) {
                consumedRightParagraphs.add(match);
            }
            result.add(WorkItemsPair.of(pair(leftParagraph, match, false), context));
        }
        rightParagraphs.stream()
                .filter(right -> !consumedRightParagraphs.contains(right))
                .forEach(right -> result.add(WorkItemsPair.of(pair(right, null, true), context)));
        return result;
    }

    private List<IWorkItem> collectParagraphs(@NotNull IModule document, boolean leftDocumentScope, @NotNull CalculatePairsContext context) {
        return document.getAllWorkItems().stream()
                .filter(workItem -> !workItem.isUnresolvable())
                .filter(workItem -> {
                    String outlineNumber = context.getOutlineNumber(workItem, leftDocumentScope);
                    return outlineNumber != null && !outlineNumber.contains("-"); // "-" means the item is not a header (e.g. "2.1-1.1")
                })
                .sorted(Comparator.comparing(workItem -> context.getOutlineNumber(workItem, leftDocumentScope), context.getOutlineNumberComparator()))
                .toList();
    }

    public String renderField(@NotNull String projectId, @NotNull String workItemId, @NotNull String revision, @NotNull String fieldId, ModelObjectReference mainObjectReference) {
        return TransactionalExecutor.executeSafelyInReadOnlyTransaction(trx -> {
            RichTextRenderTarget renderTarget = RichTextRenderTarget.PDF_EXPORT;
            InternalReadOnlyTransaction transaction = (InternalReadOnlyTransaction) trx;

            WorkItemReference workItemReference = new WorkItemReference(projectId, workItemId, revision, null);

            RichTextRenderingContext renderingContext = new RichTextRenderingContext(transaction.context(), renderTarget);
            renderingContext.setMainObjectReference(mainObjectReference != null ? mainObjectReference : workItemReference); //optional but sometimes it's important (e.g. links rendering inside rich texts)
            renderingContext.setTransaction(transaction);
            renderingContext.setDocumentOutlineNumber(true);

            FieldRichTextRenderer renderer = transaction.documents().createFieldRichTextRenderer();
            renderer.setRichTextRenderingContext(renderingContext);

            HtmlFragmentBuilder fragmentBuilder = renderTarget.selectBuilderTarget(transaction.context().createHtmlFragmentBuilderFor());
            renderer.renderField(fragmentBuilder.html(""), new WorkItemFieldReference(workItemReference, fieldId,
                    IWorkItem.KEY_LINKED_WORK_ITEMS.equals(fieldId) ? FieldRenderType.LINKED_WI_IN_DOC : FieldRenderType.IMGTXT));
            return fragmentBuilder.toString();
        });
    }

    public String renderField(@NotNull IModule module, @NotNull String fieldId) {
        return TransactionalExecutor.executeSafelyInReadOnlyTransaction(trx -> {
            RichTextRenderTarget renderTarget = RichTextRenderTarget.PDF_EXPORT;
            InternalReadOnlyTransaction transaction = (InternalReadOnlyTransaction) trx;

            RichTextRenderingContext renderingContext = new RichTextRenderingContext(transaction.context(), renderTarget);
            renderingContext.setMainObjectReference(DocumentReference.fromModuleLocation(module.getProjectId(), module.getModuleLocation().getLocationPath(), module.getRevision())); //optional but sometimes it's important (e.g. links rendering inside rich texts)
            renderingContext.setTransaction(transaction);
            renderingContext.setDocumentOutlineNumber(true);

            // create a temporary work item instance just to satisfy needs of Renderer constructor
            // this instance won't be saved because we do not call save() on it
            IWorkItem dummyInstance = trackerService.createWorkItem(module.getProject());

            HtmlFragmentBuilder fragmentBuilder = renderTarget.selectBuilderTarget(transaction.context().createHtmlFragmentBuilderFor());
            Renderer renderer = new Renderer(fragmentBuilder.html(""), renderingContext, dummyInstance, FieldRenderType.IMGTXT, "label", "fieldId", false);
            renderer.renderValue(module.getValue(fieldId));
            return fragmentBuilder.toString();
        });
    }

    /**
     * Renders blocks of a document page in one read-only transaction, each block with a renderer of its own.
     */
    public List<String> renderDocumentContentBlocks(@NotNull IModule module, @NotNull List<String> contentBlocks) {
        return TransactionalExecutor.executeSafelyInReadOnlyTransaction(transaction -> {
            ProxyDocument document = new ProxyDocument(module, (InternalReadOnlyTransaction) transaction);
            List<String> rendered = new ArrayList<>();
            for (String contentBlock : contentBlocks) {
                DocumentRendererParameters parameters = new DocumentRendererParameters(null, null);
                DocumentRenderer documentRenderer = new DocumentRenderer((InternalReadOnlyTransaction) transaction, document, RichTextRenderTarget.PDF_EXPORT, parameters);
                rendered.add(documentRenderer.render(contentBlock));
            }
            return rendered;
        });
    }

    private int getIndex(Pair<IWorkItem, IWorkItem> pairWithEmptyLeft, List<Pair<IWorkItem, IWorkItem>> pairs, CalculatePairsContext context) {
        String outlineNumber = context.getOutlineNumber(pairWithEmptyLeft.getRight(), false);
        for (int i = 0; i < pairs.size(); i++) {
            if (pairs.get(i).getRight() != null) {
                String nextOutlineNumber = context.getOutlineNumber(pairs.get(i).getRight(), false);
                if (context.getOutlineNumberComparator().compare(nextOutlineNumber, outlineNumber) > 0) {
                    return i;
                }
            }
        }
        return pairs.size();
    }

    @SuppressWarnings("squid:S1166") // Initial exception swallowed intentionally
    private Set<Pair<IWorkItem, IWorkItem>> selectOutlinePairedWorkItems(@NotNull IWorkItem workItem, boolean inversePair, @NotNull CalculatePairsContext context) {
        if (notDiffRelated(workItem, inversePair, context)) {
            return new HashSet<>();
        }

        Set<Pair<IWorkItem, IWorkItem>> branchedHeaderPair = resolveBranchedHeaderPair(workItem, inversePair, context);
        if (branchedHeaderPair != null) {
            return branchedHeaderPair;
        }

        List<IWorkItem> oppositeWorkItems = inversePair ? context.getLeftDocumentWorkItems() : context.getRightDocumentWorkItems();

        // If we found same work item in the opposite document - use it.
        // In case if we found nothing while comparing same document with different revision - use null as opposite item
        IWorkItem oppositeSameWorkItem = findSameWorkItemInOppositeDocument(workItem, oppositeWorkItems, inversePair, context);
        if (oppositeSameWorkItem != null || areEqual(context.getLeftDocument(), context.getRightDocument())) {
            return Set.of(pair(workItem, oppositeSameWorkItem, inversePair));
        }

        return pairByModuleLinks(workItem, oppositeWorkItems, inversePair, context);
    }

    /**
     * Handles the special case of headers (work items whose outline number contains no "-") when diffing branched documents:
     * a left header is kept unpaired ({@code {left, null}}), a right header is ignored altogether. Returns {@code null} when
     * the item isn't a branched-documents header, meaning the regular pairing logic should apply.
     */
    @Nullable
    private Set<Pair<IWorkItem, IWorkItem>> resolveBranchedHeaderPair(@NotNull IWorkItem workItem, boolean inversePair, @NotNull CalculatePairsContext context) {
        if (!context.isBranchedDocuments()) {
            return null;
        }
        String outlineNumber = context.getOutlineNumber(workItem, !inversePair);
        if (outlineNumber == null || outlineNumber.contains("-")) {
            return null;
        }
        return inversePair ? Set.of() : Set.of(pair(workItem, null, false));
    }

    @Nullable
    private IWorkItem findSameWorkItemInOppositeDocument(@NotNull IWorkItem workItem, @NotNull List<IWorkItem> oppositeWorkItems, boolean inversePair, @NotNull CalculatePairsContext context) {
        return oppositeWorkItems.stream().filter(w ->
                !w.isUnresolvable() &&
                        w.getId().equals(workItem.getId()) &&
                        w.getProjectId().equals(workItem.getProjectId()) &&
                        context.getOutlineNumber(w, inversePair) != null).findFirst().orElse(null);
    }

    /**
     * Pairs the work item with the work items of the opposite document it is linked to by the selected link role.
     * Links of other roles do not pair: a work item linked into the opposite document only by them has no counterpart there.
     * A work item whose only counterparts have a status to ignore is left out, as those counterparts are.
     */
    private Set<Pair<IWorkItem, IWorkItem>> pairByModuleLinks(@NotNull IWorkItem workItem, @NotNull List<IWorkItem> oppositeWorkItems, boolean inversePair, @NotNull CalculatePairsContext context) {
        Set<Pair<IWorkItem, IWorkItem>> pairs = new HashSet<>();
        AtomicBoolean counterpartIgnored = new AtomicBoolean(false);
        Stream.concat(workItem.getLinkedWorkItemsStructsDirect().stream(), workItem.getLinkedWorkItemsStructsBack().stream()).forEach(linkedWorkItemStruct -> {
            IWorkItem linkedStructItem = linkedWorkItemStruct.getLinkedItem();
            IWorkItem linkedWorkItem = oppositeWorkItems.stream().filter(w -> Objects.equals(w.getId(), linkedStructItem.getId())).findFirst().orElse(null);

            if (linkedWorkItem != null && context.getOutlineNumber(linkedWorkItem, inversePair) != null && context.isSuitableLinkRole(linkedWorkItemStruct.getLinkRole())) {
                if (inversePair && context.hasStatusToIgnore(linkedWorkItem)) {
                    counterpartIgnored.set(true);
                } else {
                    pairs.add(pair(workItem, linkedWorkItem, inversePair));
                }
            }
        });
        return pairs.isEmpty() && !counterpartIgnored.get() ? Set.of(pair(workItem, null, inversePair)) : pairs;
    }

    private boolean notDiffRelated(@NotNull IWorkItem workItem, boolean inversePair, @NotNull CalculatePairsContext context) {
        return workItem.isUnresolvable() || context.getOutlineNumber(workItem, !inversePair) == null || (!inversePair && context.hasStatusToIgnore(workItem));
    }

    @NotNull
    public String replaceLinksToPairedWorkItems(@NotNull IWorkItem from, @NotNull IWorkItem to, @NotNull String linkRole, @NotNull String html) {
        if (Objects.equals(from.getProjectId(), to.getProjectId())) {
            return html; // do not modify links when copying data between same project work items
        }
        return rewriteWorkItemLinks(from, html, workItem -> getPairedWorkItems(workItem, to.getProjectId(), linkRole).stream().findFirst().orElse(null));
    }

    /**
     * Rewrites work item links of a rich text field, replacing every link whose target has a counterpart in the target
     * project with a link to that counterpart. Links without a counterpart keep pointing to the original work item and
     * get an explicit 'data-scope', otherwise they would be broken in the target project.
     *
     * @param from                work item the rich text belongs to, its project is the default scope of a link without an explicit one
     * @param counterpartResolver resolves the counterpart of a linked work item, returning {@code null} if there is none
     */
    @NotNull
    public String rewriteWorkItemLinks(@NotNull IWorkItem from, @NotNull String html, @NotNull UnaryOperator<IWorkItem> counterpartResolver) {
        Pattern pattern = Pattern.compile(LinksHandler.LINK_REGEX);
        Matcher matcher = pattern.matcher(html);

        StringBuilder buf = new StringBuilder();
        while (matcher.find()) {
            String match = matcher.group();
            String projectId = LinksHandler.extractAttribute(DATA_SCOPE_PATTERN, match, from.getProjectId());
            String workItemId = matcher.group("workItemId");
            String revision = LinksHandler.extractAttribute(DATA_REVISION_PATTERN, match, null);
            IWorkItem workItem;
            try {
                workItem = getWorkItem(projectId, workItemId, revision);
            } catch (Exception e) {
                logger.error("Cannot get work item %s/%s/%s".formatted(projectId, workItemId, revision), e);
                continue;
            }
            IWorkItem pairedWorkItem = counterpartResolver.apply(workItem);
            if (pairedWorkItem != null) {
                projectId = ""; // when we place link to the wi from target project there's no need to set 'data-scope' explicitly
                workItemId = pairedWorkItem.getId();
                revision = pairedWorkItem.getRevision();
            }

            // Even if we don't find paired item we must proceed at least for inserting
            // proper 'data-scope' - otherwise link will be completely broken
            String idEntry = "data-item-id=\"%s\"".formatted(workItemId);
            if (!StringUtils.isEmpty(projectId)) {
                idEntry = idEntry + " data-scope=\"%s\"".formatted(projectId);
            }
            if (!StringUtils.isEmpty(revision)) {
                idEntry = idEntry + " data-revision=\"%s\"".formatted(revision);
            }
            // cleanup revision & scope (the new attributes are part of 'idEntry') and the spaces they leave behind
            String rewrittenLink = DATA_SCOPE_ATTRIBUTE.matcher(match).replaceAll("");
            rewrittenLink = DATA_REVISION_ATTRIBUTE.matcher(rewrittenLink).replaceAll("");
            rewrittenLink = REPEATED_SPACES.matcher(rewrittenLink).replaceAll(" ");
            matcher.appendReplacement(buf, DATA_ITEM_ID_ATTRIBUTE.matcher(rewrittenLink).replaceAll(idEntry));
        }
        matcher.appendTail(buf);
        return buf.toString();
    }

    public @NotNull List<IWorkItem> getWorkItems(@NotNull String projectId, @NotNull List<String> workItemIds) {
        ITrackerProject trackerProject = this.getTrackerProject(projectId);
        return workItemIds.stream()
                .filter(id -> !StringUtils.isEmptyTrimmed(id))
                .map(trackerProject::getWorkItem)
                .filter(workItem -> !workItem.isUnresolvable()).toList();
    }

    @SuppressWarnings("squid:S1166") // Initial exception swallowed intentionally
    public List<IWorkItem> getPairedWorkItems(@NotNull IWorkItem toWorkItem, @NotNull String targetProjectId, @Nullable String linkRoleId) {
        if (linkRoleId == null) {
            // No link role means no cross-document pairing — used when comparing different revisions of the same document.
            return Collections.emptyList();
        }
        return Stream.concat(toWorkItem.getLinkedWorkItemsStructsDirect().stream(), toWorkItem.getLinkedWorkItemsStructsBack().stream())
                .filter(linkedWorkItemStruct -> linkedWorkItemStruct.getLinkRole() != null && linkedWorkItemStruct.getLinkRole().getId().equals(linkRoleId))
                .map(linkedWorkItemStruct -> {
                    Optional<IWorkItem> optionalLinkedWorkItem = Optional.empty();

                    IWorkItem linkedWorkItem = linkedWorkItemStruct.getLinkedItem();
                    if (linkedWorkItem.isUnresolvable()) {
                        // WorkItem can already be deleted or refer already deleted project, so we read it from certain revision
                        try {
                            optionalLinkedWorkItem = Optional.of(getWorkItem(linkedWorkItem.getProjectId(), linkedWorkItem.getId(), linkedWorkItemStruct.getRevision()));
                        } catch (Exception e) {
                            logger.info("Potential broken link: %s/%s:%s".formatted(linkedWorkItem.getProjectId(), linkedWorkItem.getId(), linkedWorkItemStruct.getRevision()));
                        }
                    } else {
                        optionalLinkedWorkItem = Optional.of(linkedWorkItem);
                    }
                    return optionalLinkedWorkItem;
                })
                .filter(Optional::isPresent)
                .map(Optional::get)
                .filter(linkedWorkItem -> Objects.equals(targetProjectId, linkedWorkItem.getProjectId()))
                .toList();
    }

    private Pair<IWorkItem, IWorkItem> pair(IWorkItem leftWorkItem, IWorkItem rightWorkItem, boolean inverse) {
        return inverse ? Pair.of(rightWorkItem, leftWorkItem) : Pair.of(leftWorkItem, rightWorkItem);
    }

    private boolean areEqual(@NotNull IModule leftDocument, IModule rightDocument) {
        return rightDocument != null && leftDocument.getProjectId().equals(rightDocument.getProjectId()) && leftDocument.getCreated().equals(rightDocument.getCreated());
    }

    public IAttachment getAttachment(WorkItemAttachmentIdentifier identifier) {
        if (Stream.of(identifier.getProjectId(), identifier.getWorkItemId(), identifier.getAttachmentId()).anyMatch(StringUtils::isEmptyTrimmed)) {
            throw new IllegalArgumentException("All 3 parameters should be provided to locate an attachment: 'projectId', 'workItemId', 'attachmentId'");
        }
        return TransactionalExecutor.executeInReadOnlyTransaction(transaction -> {
            IWorkItem workItem = getWorkItem(identifier.getProjectId(), identifier.getWorkItemId());
            return workItem.getAttachment(identifier.getAttachmentId());
        });
    }

    public Collection<WorkItemField> getAllWorkItemFields(@NotNull String projectId) {
        Set<WorkItemField> fields = new TreeSet<>(getStandardFields());

        ITrackerProject trackerProject = getTrackerProject(projectId);
        IContextId contextId = trackerProject.getContextId();
        List<ITypeOpt> wiTypes = trackerProject.getWorkItemTypeEnum().getAllOptions();
        for (ITypeOpt wiType : wiTypes) {
            fields.addAll(getCustomFields(contextId, wiType));
        }

        return fields;
    }

    /**
     * Lists the custom fields which documents of the given project can have: the fields of all document types,
     * then those of each type. A field defined for several types is listed once, with the names of those types.
     */
    public @NotNull List<DocumentField> getAllDocumentFields(@NotNull String projectId) {
        ITrackerProject trackerProject = getTrackerProject(projectId);
        IContextId contextId = trackerProject.getContextId();
        ICustomFieldsService customFieldsService = trackerService.getDataService().getCustomFieldsService();

        Map<String, DocumentField> fields = new LinkedHashMap<>();
        for (ICustomField customField : customFieldsService.getCustomFields(IModule.PROTO, contextId, null)) {
            fields.putIfAbsent(customField.getId(), DocumentField.builder().key(customField.getId()).name(customField.getName()).build());
        }
        Set<String> forAllTypes = new HashSet<>(fields.keySet());
        for (ITypeOpt documentType : trackerProject.getModuleTypeEnum().getAllOptions()) {
            for (ICustomField customField : customFieldsService.getCustomFields(IModule.PROTO, contextId, documentType.getId())) {
                if (!forAllTypes.contains(customField.getId())) {
                    fields.computeIfAbsent(customField.getId(), id -> DocumentField.builder().key(id).name(customField.getName()).build())
                            .getDocumentTypes().add(documentType.getName());
                }
            }
        }
        return fields.values().stream().sorted(Comparator.comparing(DocumentField::getName).thenComparing(DocumentField::getKey)).toList();
    }

    /**
     * Reads the named fields diff configuration in the scope of the given project.
     */
    public @NotNull FieldsDiffModel getFieldsDiffModel(@NotNull String projectId, @NotNull String configName) {
        FieldsDiffSettings settings = (FieldsDiffSettings) NamedSettingsRegistry.INSTANCE.getByFeatureName(FieldsDiffSettings.FEATURE_NAME);
        return settings.read(ScopeUtils.getScopeFromProject(projectId), SettingId.fromName(configName), null);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    List<WorkItemField> getStandardFields() {
        IPrototype workItemPrototype = getTrackerService().getDataService().getPrototype(IWorkItem.PROTO);
        IPObject workItemInstance = getTrackerService().getDataService().createInstance(IWorkItem.PROTO);

        List<String> keyNames = new ArrayList<>(workItemPrototype.getKeyNames());
        return keyNames.stream()
                .filter(workItemPrototype::isKeyDefined)
                .map(keyName -> WorkItemField.builder()
                        .key(keyName)
                        .name(workItemInstance.getFieldLabel(keyName)) // Field label can be obtained only via work item instance, attempt to obtain it via prototype throws UnsupportedOperationException
                        .required(workItemPrototype.isKeyRequired(keyName))
                        .readOnly(workItemPrototype.isKeyReadOnly(keyName))
                        .build())
                .toList();
    }

    List<WorkItemField> getCustomFields(@NotNull IContextId contextId, @NotNull ITypeOpt workItemType) {
        List<ICustomField> customFields = getCustomFieldsForType(contextId, workItemType);

        return customFields.stream()
                .map(customField -> WorkItemField.builder()
                        .key(customField.getId())
                        .name(customField.getName())
                        .required(customField.isRequired())
                        .customField(true)
                        .defaultValue(customField.getDefaultValue())
                        .wiTypeId(workItemType.getId())
                        .wiTypeName(workItemType.getName())
                        .build())
                .toList();
    }

    private @NotNull List<ICustomField> getCustomFieldsForType(@NotNull IContextId contextId, @NotNull ITypeOpt workItemType) {
        ICustomFieldsService customFieldsService = trackerService.getDataService().getCustomFieldsService();
        final Collection<ICustomField> customFieldsForAllTypes = customFieldsService.getCustomFields(IWorkItem.PROTO, contextId, null); // get custom fields for WorkItem with any type in the project (-- All Types --)
        final Collection<ICustomField> customFieldsForTypeId = customFieldsService.getCustomFields(IWorkItem.PROTO, contextId, workItemType.getId()); // get custom fields for WorkItem with specific type in the project

        return Stream.concat(customFieldsForAllTypes.stream(), customFieldsForTypeId.stream()).toList();
    }

    public void evictDocumentsCache(DocumentIdentifier... documents) {
        Subject userSubject = RequestContextUtil.getUserSubject();
        for (DocumentIdentifier documentIdentifier : documents) {
            IModule document = getDocumentWithFilledRevision(documentIdentifier.getProjectId(), documentIdentifier.getSpaceId(),
                    documentIdentifier.getName(), documentIdentifier.getRevision());
            documentWorkItemsCache.evictDocumentFromCache(document, userSubject);
        }
    }

    public IModule getModule(@NotNull DocumentIdentifier documentIdentifier) {
        return getModule(documentIdentifier.getProjectId(), documentIdentifier.getSpaceId(), documentIdentifier.getName(), documentIdentifier.getRevision());
    }

    /**
     * Login of the user the current call runs as.
     */
    public @Nullable String getCurrentUser() {
        return securityService.getCurrentUser();
    }

    /**
     * Subject of the user the current call runs as. Work handed to a job takes it along: a job thread carries no
     * subject of its own, and Polarion answers a call of nobody with unresolvable objects.
     */
    public @Nullable Subject getCurrentSubject() {
        return securityService.getCurrentSubject();
    }

    public boolean hasSufficientPermissions() {
        return securityService.hasPermission(AdministrationPermission.forAction(AdministrationPermission.ACTION_PROJECT_CREATE), null);
    }

    public boolean userAuthorizedForMerge(@NotNull String projectId) {
        AuthorizationModel projectCustomFieldsSettingsModel = (AuthorizationModel)
                NamedSettingsRegistry.INSTANCE.getByFeatureName(AuthorizationSettings.FEATURE_NAME).read(
                        ScopeUtils.getScopeFromProject(projectId), SettingId.fromName(NamedSettings.DEFAULT_NAME), null);
        List<String> allowedRoles = projectCustomFieldsSettingsModel.getAllRoles();

        String currentUser = securityService.getCurrentUser();
        Collection<String> globalRoles = securityService.getRolesForUser(currentUser);
        if (globalRoles.stream().anyMatch(allowedRoles::contains)) {
            return true;
        } else {
            IContextId projectContext = getTrackerProject(projectId).getContextId();
            Collection<String> projectRoles = securityService.getRolesForUser(currentUser, projectContext);
            return projectRoles.stream().anyMatch(allowedRoles::contains);
        }
    }

}
