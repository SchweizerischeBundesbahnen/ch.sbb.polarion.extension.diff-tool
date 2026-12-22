import useRemote from "@/services/useRemote";
import {toMergeSelections} from "@/components/documents/layout/layoutDiff";
import {responseError} from "@/services/responseError";

// Reports the end of a loading only if no later loading superseded it. The caller still gets the response.
const ifLatestLoading = (loadingContext, loadingId, report) => {
  if (loadingContext.isLatestLoading(loadingId)) {
    report();
  }
};

export default function useDiffService() {
  const remote = useRemote();

  const sendDocumentsDiffRequest = (searchParams, configCacheId, loadingContext, syncStructure) => {
    const leftDocument = getDocumentFromSearchParams(searchParams, 'source');
    const rightDocument = getDocumentFromSearchParams(searchParams, 'target');

    const loadingId = loadingContext.pairsLoadingStarted(); // In spite the fact that initial state is "loading", user can re-initiate loading by changing search parameters

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/diff/documents`,
        body: JSON.stringify({
          leftDocument: leftDocument,
          rightDocument: rightDocument,
          branchedDocuments: searchParams.get('branched'),
          linkRole: searchParams.get('linkRole'),
          configName: searchParams.get('config'),
          configCacheBucketId: configCacheId,
          syncStructure: syncStructure
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponse(response);
          })
          .then(data =>  {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.pairsLoadingFinished(getFilteredPairs(data.pairedWorkItems.slice(), searchParams)));
            resolve(data);
          })
          .catch(error => {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.pairsLoadingFinishedWithError(error && error.message));
            reject(error);
          });
    });
  };

  const sendDocumentsFieldsDiffRequest = (searchParams, compareEnumsById, compareOnlyMutualFields, loadingContext) => {
    const leftDocument = getDocumentFromSearchParams(searchParams, 'source');
    const rightDocument = getDocumentFromSearchParams(searchParams, 'target');

    const loadingId = loadingContext.fieldsDiffLoadingStarted(); // In spite the fact that initial state is "loading", user can re-initiate loading by changing search parameters

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/diff/documents-fields`,
        body: JSON.stringify({
          leftDocument: leftDocument,
          rightDocument: rightDocument,
          compareEnumsById: compareEnumsById,
          compareOnlyMutualFields: compareOnlyMutualFields,
          configName: searchParams.get('fieldsConfig')
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponse(response);
          })
          .then(data =>  {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.fieldsDiffLoadingFinished());
            resolve(data);
          })
          .catch(error => {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.fieldsDiffLoadingFinishedWithError(error && error.message));
            reject(error);
          });
    });
  };

  // A layout diff loads in one request, as a fields diff does, so it reports its loading the same way
  const sendDocumentsLayoutDiffRequest = (searchParams, loadingContext) => {
    const leftDocument = getDocumentFromSearchParams(searchParams, 'source');
    const rightDocument = getDocumentFromSearchParams(searchParams, 'target');

    const loadingId = loadingContext.fieldsDiffLoadingStarted();

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/diff/documents-layout`,
        body: JSON.stringify({
          leftDocument: leftDocument,
          rightDocument: rightDocument
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponse(response);
          })
          .then(data => {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.fieldsDiffLoadingFinished());
            resolve(data);
          })
          .catch(error => {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.fieldsDiffLoadingFinishedWithError(error && error.message));
            reject(error);
          });
    });
  };

  const sendDocumentsContentDiffRequest = (searchParams, configCacheId, loadingContext) => {
    const leftDocument = getDocumentFromSearchParams(searchParams, 'source');
    const rightDocument = getDocumentFromSearchParams(searchParams, 'target');

    const loadingId = loadingContext.pairsLoadingStarted(); // In spite the fact that initial state is "loading", user can re-initiate loading by changing search parameters

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/diff/documents-content`,
        body: JSON.stringify({
          leftDocument: leftDocument,
          rightDocument: rightDocument,
          branchedDocuments: searchParams.get('branched'),
          linkRole: searchParams.get('linkRole'),
          configName: searchParams.get('config'),
          configCacheBucketId: configCacheId
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponse(response);
          })
          .then(data =>  {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.contentDiffLoadingFinished());
            resolve(data);
          })
          .catch(error => {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.contentDiffLoadingFinishedWithError(error && error.message));
            reject(error);
          });
    });
  };

  const getFilteredPairs = (pairs, searchParams) => {
    const hashId = searchParams.get("additionalParams");
    if (!hashId || !localStorage) {
      return pairs;
    }
    const raw = localStorage.getItem(hashId + "_additionalParams");
    if (!raw) {
      return pairs;
    }
    let parsed;
    try {
      parsed = JSON.parse(raw);
    } catch {
      return pairs;
    }
    if (!parsed || !parsed.filter || typeof parsed.filter.value !== "string") {
      return pairs;
    }

    let filter = parsed.filter.value;
    if (filter.includes(",")) {
      filter = filter.split(",");
    } else if (filter.includes(" ")) {
      filter = filter.split(" ");
    }
    if (parsed.filter.type === "exclude") {
      return pairs.filter(pair => !pair.leftWorkItem || !filter.includes(pair.leftWorkItem.id));
    } else if (parsed.filter.type === "include") {
      return pairs.filter(pair => pair.leftWorkItem && filter.includes(pair.leftWorkItem.id));
    }

    return pairs;
  };

  const sendFindWorkItemsPairsRequest = (searchParams, loadingContext) => {
    const loadingId = loadingContext.pairsLoadingStarted(); // In spite the fact that initial state is "loading", user can re-initiate loading by changing search parameters

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/diff/workitems-pairs`,
        body: JSON.stringify({
          leftProjectId: searchParams.get('sourceProjectId'),
          rightProjectId: searchParams.get('targetProjectId'),
          leftWorkItemIds: getWorkItemIds(searchParams),
          linkRole: searchParams.get('linkRole'),
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponse(response);
          })
          .then(data =>  {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.pairsLoadingFinished(data.pairedWorkItems.slice()));
            resolve(data);
          })
          .catch(error => {
            ifLatestLoading(loadingContext, loadingId, () => loadingContext.pairsLoadingFinishedWithError(error && error.message));
            reject(error);
          });
    });
  };

  const sendCollectionsDiffRequest = (searchParams) => {
    const leftCollection = getCollectionFromSearchParams(searchParams, 'source');
    const rightCollection = getCollectionFromSearchParams(searchParams, 'target');

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/diff/collections`,
        body: JSON.stringify({
          leftCollection: leftCollection,
          rightCollection: rightCollection,
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponse(response);
          })
          .then(data =>  {
            resolve(data);
          })
          .catch(error => {
            handleErrorResponse(error, reject);
          });
    });
  };

  const sendCreateTargetDocumentRequest = (sourceDocument, targetProjectId, targetConfiguration, linkRole) => {
    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/projects/${sourceDocument.projectId}/spaces/${sourceDocument.spaceId}/documents/${sourceDocument.id}/duplicate${sourceDocument.revision ? `?revision=${encodeURIComponent(sourceDocument.revision)}` : ""}`,
        body: JSON.stringify({
          targetDocumentIdentifier: {
            projectId: targetProjectId,
            spaceId: sourceDocument.spaceId,
            name: sourceDocument.id
          },
          targetDocumentTitle: sourceDocument.title,
          configName: targetConfiguration,
          linkRoleId: linkRole,
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponseAndSessionExpire(response, reject);
          })
          .then((data) =>  {
            resolve(data);
          })
          .catch(error => {
            handleErrorResponse(error, reject);
          });
    });
  };

  const getWorkItemIds = (searchParams) => {
    const idsHash = searchParams.get("ids");
    let idsKey = idsHash && (idsHash + "_ids");
    if (idsHash && localStorage.getItem(idsKey)) {
      return localStorage.getItem(idsKey).split(",");
    }
    return [];
  };

  const sendDocumentsMergeRequest = (searchParams, mergeDirection, linkRoleDirection, configCacheId, loadingContext, mergingContext, docsData,
                                     allowReferencedWorkItemMerge, preserveComments, copyMissingDocumentAttachments, updateAttachmentReferences) => {
    const leftDocument = getDocumentFromSearchParams(searchParams, 'source');
    const rightDocument = getDocumentFromSearchParams(searchParams, 'target');
    leftDocument.moduleXmlRevision = docsData.leftDocument.moduleXmlRevision;
    rightDocument.moduleXmlRevision = docsData.rightDocument.moduleXmlRevision;

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/merge/documents`,
        body: JSON.stringify({
          leftDocument: leftDocument,
          rightDocument: rightDocument,
          mergeDirection: mergeDirection,
          linkRole: searchParams.get('branched') === "true" ? "branched_from" : searchParams.get('linkRole'),
          linkRoleDirection: linkRoleDirection,
          configName: searchParams.get('config'),
          configCacheBucketId: configCacheId,
          pairs: filterRedundant(mergingContext.getSelectedValues()),
          allowReferencedWorkItemMerge: allowReferencedWorkItemMerge,
          preserveComments: preserveComments,
          copyMissingDocumentAttachments: copyMissingDocumentAttachments,
          updateAttachmentReferences: updateAttachmentReferences
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponseAndSessionExpire(response, reject);
          })
          .then((data) =>  {
            loadingContext.reload(mergingContext.getSelectedIndexes());
            resolve(data);
          })
          .catch(error => {
            handleErrorResponse(error, reject);
          });
    });
  };

  const sendDocumentsFieldsMergeRequest = (searchParams, mergeDirection, loadingContext, mergingContext, docsData) => {
    const leftDocument = getDocumentFromSearchParams(searchParams, 'source');
    const rightDocument = getDocumentFromSearchParams(searchParams, 'target');
    leftDocument.moduleXmlRevision = docsData.leftDocument.moduleXmlRevision;
    rightDocument.moduleXmlRevision = docsData.rightDocument.moduleXmlRevision;

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/merge/documents-fields`,
        body: JSON.stringify({
          leftDocument: leftDocument,
          rightDocument: rightDocument,
          mergeDirection: mergeDirection,
          fieldIds: mergingContext.getSelectedValues(),
          configName: searchParams.get('fieldsConfig')
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponseAndSessionExpire(response, reject);
          })
          .then((data) =>  {
            resolve(data);
          })
          .catch(error => {
            handleErrorResponse(error, reject);
          });
    });
  };

  // Both revisions go along: the selection names differences of the diff, so neither document may have changed since
  const sendDocumentsLayoutMergeRequest = (searchParams, mergeDirection, mergingContext, docsData) => {
    const leftDocument = getDocumentFromSearchParams(searchParams, 'source');
    const rightDocument = getDocumentFromSearchParams(searchParams, 'target');
    leftDocument.moduleXmlRevision = docsData.leftDocument.moduleXmlRevision;
    rightDocument.moduleXmlRevision = docsData.rightDocument.moduleXmlRevision;

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/merge/documents-layout`,
        body: JSON.stringify({
          leftDocument: leftDocument,
          rightDocument: rightDocument,
          mergeDirection: mergeDirection,
          layouts: toMergeSelections(mergingContext.getSelectedValues())
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponseAndSessionExpire(response, reject);
          })
          .then((data) => {
            resolve(data);
          })
          .catch(error => {
            handleErrorResponse(error, reject);
          });
    });
  };

  const sendDocumentsContentMergeRequest = (searchParams, mergeDirection, loadingContext, mergingContext, docsData, preserveComments) => {
    const leftDocument = getDocumentFromSearchParams(searchParams, 'source');
    const rightDocument = getDocumentFromSearchParams(searchParams, 'target');
    leftDocument.moduleXmlRevision = docsData.leftDocument.moduleXmlRevision;
    rightDocument.moduleXmlRevision = docsData.rightDocument.moduleXmlRevision;

    const pairs = [];
    for (let index of mergingContext.getSelectedIndexes()) {
      const selectedBlock = mergingContext.getValue(index);
      const anchorsPair = selectedBlock && selectedBlock.anchorsPair;
      if (anchorsPair && anchorsPair.leftAnchor && anchorsPair.rightAnchor) {
        pairs.push({
          leftWorkItemId: anchorsPair.leftAnchor.id,
          rightWorkItemId: anchorsPair.rightAnchor.id,
          contentPosition: selectedBlock.contentPosition,
          blockIndex: selectedBlock.blockIndex
        });
      }
    }

    if (pairs.length === 0) {
      return Promise.resolve({
        mergeReport: {},
        success: false,
        mergingContentNotPossible: true
      });
    }

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/merge/documents-content`,
        body: JSON.stringify({
          leftDocument: leftDocument,
          rightDocument: rightDocument,
          mergeDirection: mergeDirection,
          preserveComments: preserveComments,
          pairs: pairs
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponseAndSessionExpire(response, reject);
          })
          .then((data) =>  {
            resolve(data);
          })
          .catch(error => {
            handleErrorResponse(error, reject);
          });
    });
  };

  const sendWorkItemsMergeRequest = (searchParams, mergeDirection, linkRoleDirection, configCacheId, loadingContext, mergingContext, updateAttachmentReferences) => {

    return new Promise((resolve, reject) => {
      remote.sendRequest({
        method: "POST",
        url: `/merge/workitems`,
        body: JSON.stringify({
          leftProject: {
            id: searchParams.get(`sourceProjectId`)
          },
          rightProject: {
            id: searchParams.get(`targetProjectId`)
          },
          mergeDirection: mergeDirection,
          linkRole: searchParams.get('linkRole'),
          linkRoleDirection: linkRoleDirection,
          configName: searchParams.get('config'),
          configCacheBucketId: configCacheId,
          updateAttachmentReferences: updateAttachmentReferences,
          pairs: mergingContext.getSelectedValues()
        }),
        contentType: "application/json"
      })
          .then(response => {
            return handleResponseAndSessionExpire(response, reject);
          })
          .then((data) =>  {
            loadingContext.reload(mergingContext.getSelectedIndexes());
            resolve(data);
          })
          .catch(error => {
            handleErrorResponse(error, reject);
          });
    });
  };

  const filterRedundant = (selectedPairs) => {
    const filteredPairs = [];
    selectedPairs.forEach(pair => {
      let redundant = false;
      // Exclude mirrored items in case of moving items (such redundant selection is done automatically on UI for better usability)
      if (pair.leftWorkItem && pair.rightWorkItem && (pair.leftWorkItem.movedOutlineNumber || pair.rightWorkItem.outlineNumber)) {
        for (let filtered of filteredPairs) {
          if (filtered.leftWorkItem && pair.leftWorkItem.outlineNumber === filtered.leftWorkItem.outlineNumber) {
            redundant = true;
            break;
          }
        }
      }
      if (!redundant) {
        filteredPairs.push(pair);
      }
    });
    return filteredPairs;
  };

  const getCollectionFromSearchParams = (searchParams, prefix) => {
    return {
      projectId: searchParams.get(`${prefix}ProjectId`),
      id: searchParams.get(`${prefix}CollectionId`),
    };
  };

  const getDocumentFromSearchParams = (searchParams, prefix) => {
    return {
      projectId: searchParams.get(`${prefix}ProjectId`),
      spaceId: searchParams.get(`${prefix}SpaceId`),
      name: searchParams.get(`${prefix}Document`),
      revision: searchParams.get(`${prefix}Revision`)
    };
  };

  const diffsExist = (workItemsPair, diffs, branchedDocuments) => {
    if (diffs && (diffs.length > 1 || (diffs.length === 1 && diffs[0].id !== 'outlineNumber'))) {
      return true; // Content differs. Outline number difference shouldn't be taken into account, cause this means moved item, not content difference
    } else if ((workItemsPair.leftWorkItem?.movedOutlineNumber || workItemsPair.rightWorkItem?.movedOutlineNumber) && !branchedDocuments) {
      return true; // Work item was moved, so there's a difference. Not related to branched documents
    } else if (!workItemsPair.leftWorkItem || !workItemsPair.rightWorkItem) {
      return true; // Work item was deleted/created, so there's a difference
    } else if (((workItemsPair.leftWorkItem?.referenced && !workItemsPair.rightWorkItem?.referenced) ||
        (!workItemsPair.leftWorkItem?.referenced && workItemsPair.rightWorkItem?.referenced)) && !branchedDocuments) {
      return true; // Work items have a referenced mismatch: one is referenced while the other is not. Not related to branched documents
    } else {
      return false; // If no conditions above were met - no difference
    }
  };

  const handleResponseAndSessionExpire = (response, reject) => {
    if (response.headers?.get("x-com-ibm-team-repository-web-auth-msg") === "authrequired") {
      return reject("Your session has expired. Please refresh the page to log in. Note that any unsaved changes will be lost.");
    }
    return handleResponse(response);
  };

  const handleResponse = async (response) => {
    if (!response.ok) {
      throw await responseError(response);
    }
    return response.json();
  };

  const handleErrorResponse = (error, reject) => {
    return reject(error && error.message);
  };

  return {
    sendDocumentsDiffRequest,
    sendDocumentsFieldsDiffRequest,
    sendDocumentsContentDiffRequest,
    sendDocumentsLayoutDiffRequest,
    sendFindWorkItemsPairsRequest,
    sendCollectionsDiffRequest,
    sendCreateTargetDocumentRequest,
    sendDocumentsMergeRequest,
    sendWorkItemsMergeRequest,
    sendDocumentsFieldsMergeRequest,
    sendDocumentsContentMergeRequest,
    sendDocumentsLayoutMergeRequest,
    diffsExist
  };
}
