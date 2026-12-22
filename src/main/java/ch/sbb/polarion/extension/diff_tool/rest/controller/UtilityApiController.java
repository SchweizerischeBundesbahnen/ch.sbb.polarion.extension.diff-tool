package ch.sbb.polarion.extension.diff_tool.rest.controller;

import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentDuplicateParams;
import ch.sbb.polarion.extension.diff_tool.rest.model.DocumentIdentifier;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.CommunicationSettings;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.Document;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentField;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.DocumentRevision;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.LinkRoleOption;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.Space;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemField;
import ch.sbb.polarion.extension.diff_tool.rest.model.diff.WorkItemStatus;
import ch.sbb.polarion.extension.diff_tool.rest.model.settings.LinkRole;
import ch.sbb.polarion.extension.generic.rest.filter.Secured;
import ch.sbb.polarion.extension.generic.util.ExtensionInfo;

import jakarta.inject.Singleton;
import jakarta.ws.rs.Path;
import java.util.Collection;
import java.util.List;

@Singleton
@Secured
@Path("/api")
public class UtilityApiController extends UtilityInternalController {
    @Override
    public Collection<Space> getSpaces(String projectId) {
        return polarionService.callPrivileged(() -> super.getSpaces(projectId));
    }

    @Override
    public List<Document> getDocuments(String projectId, String spaceId) {
        return polarionService.callPrivileged(() -> super.getDocuments(projectId, spaceId));
    }

    @Override
    public List<DocumentRevision> getDocumentRevisions(String projectId, String spaceId, String docName) {
        return polarionService.callPrivileged(() -> super.getDocumentRevisions(projectId, spaceId, docName));
    }

    @Override
    public Collection<WorkItemField> getAllWorkItemFields(String projectId) {
        return polarionService.callPrivileged(() -> super.getAllWorkItemFields(projectId));
    }

    @Override
    public Collection<DocumentField> getAllDocumentFields(String projectId) {
        return polarionService.callPrivileged(() -> super.getAllDocumentFields(projectId));
    }

    @Override
    public Collection<LinkRole> getAllHyperlinkRoles(String projectId) {
        return polarionService.callPrivileged(() -> super.getAllHyperlinkRoles(projectId));
    }

    @Override
    public Collection<LinkRole> getAllLinkedWorkItemRoles(String projectId) {
        return polarionService.callPrivileged(() -> super.getAllLinkedWorkItemRoles(projectId));
    }

    @Override
    public Collection<WorkItemStatus> getAllWorkItemStatuses(String projectId) {
        return polarionService.callPrivileged(() -> super.getAllWorkItemStatuses(projectId));
    }

    @Override
    public Collection<LinkRoleOption> getLinkRoles(String projectId) {
        return polarionService.callPrivileged(() -> super.getLinkRoles(projectId));
    }

    @Override
    public DocumentIdentifier createDocumentDuplicate(String projectId, String spaceId, String documentName, String revision, DocumentDuplicateParams documentDuplicateParams) {
        return polarionService.callPrivileged(() -> super.createDocumentDuplicate(projectId, spaceId, documentName, revision, documentDuplicateParams));
    }

    @Override
    public CommunicationSettings getCommunicationSettings() {
        return polarionService.callPrivileged(super::getCommunicationSettings);
    }

    @Override
    public ExtensionInfo getExtensionInfo() {
        return polarionService.callPrivileged(super::getExtensionInfo);
    }

}
