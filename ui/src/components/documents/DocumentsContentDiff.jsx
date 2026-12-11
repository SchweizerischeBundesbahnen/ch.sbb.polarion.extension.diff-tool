import {useContext, useEffect, useState} from "react";
import AppContext from "@/components/AppContext";
import {useDataSearchParams} from "@/router/navigation";
import useDiffBodyClassName from "@/utils/useDiffBodyClassName";
import useDiffService from "@/services/useDiffService";
import useLoadingContext from "@/components/loading/useLoadingContext";
import useEmbedReporter from "@/embed/useEmbedReporter";
import CollectionHeader from "@/components/collections/CollectionHeader";
import DocumentProjectHeader from "@/components/documents/DocumentProjectHeader";
import {DocumentSpaceHeader, DocumentTitleHeader} from "@/components/documents/DocumentHeader";
import MergePane from "@/components/merge/MergePane";
import ErrorsOverlay from "@/components/ErrorsOverlay";
import MergeInProgressOverlay from "@/components/merge/MergeInProgressOverlay";
import Modal from "@/components/Modal";
import MergeResultModal from "@/components/merge/MergeResultModal";
import {v4 as uuidv4} from "uuid";
import AppAlert from "@/components/AppAlert";
import {useMergingContext} from "@/components/merge/useMergingContext";
import Loading from "@/components/loading/Loading";
import ContentAnchorsDiff, {blockSelection, blockSelectionIndex, CONTENT_POSITIONS, contentBlocks} from "@/components/documents/ContentAnchorsDiff";
import {DIFF_SIDES} from "@/components/diff/DiffLeaf";
import useSwapDocuments from "@/utils/useSwapDocuments";
import ComparisonHeader from "@/components/ComparisonHeader";
import SwapDocumentsButton from "@/components/SwapDocumentsButton";
import * as DiffTypes from "@/DiffTypes";

const REQUIRED_PARAMS = ['sourceProjectId', 'sourceSpaceId', 'sourceDocument', 'targetProjectId', 'targetSpaceId', 'targetDocument'];

export default function DocumentsContentDiff({ enclosingCollections }) {
  const context = useContext(AppContext);
  const searchParams = useDataSearchParams();
  const diffBodyClassName = useDiffBodyClassName();
  const diffService = useDiffService();
  const swapDocuments = useSwapDocuments();

  const loadingContext = useLoadingContext();
  useEmbedReporter(loadingContext);
  const mergingContext = useMergingContext({contentDiffing: true});

  const [docsData, setDocsData] = useState(null);
  const [mergeInProgress, setMergeInProgress] = useState(false);
  const [mergeError, setMergeError] = useState("");
  const [mergeErrorModalVisible, setMergeErrorModalVisible] = useState(false);
  const [mergeReport, setMergeReport] = useState({});
  const [mergeDeniedWarning, setMergeDeniedWarning] = useState(false);  // means that merge operation was denied because displayed state of documents is not last one
  const [sourceChangedWarning, setSourceChangedWarning] = useState(false);  // means that merge operation was denied because the source document changed since the diff
  const [mergeNotAuthorizedWarning, setMergeNotAuthorizedWarning] = useState(false);  // means that merge to target document is not authorized for current user
  const [mergingContentNotPossible, setMergingContentNotPossible] = useState(false);  // when there are no single pair for which both left and right anchors are defined
  const [mergeReportModalVisible, setMergeReportModalVisible] = useState(false);

  useEffect(() => {
    const missingParams = REQUIRED_PARAMS.filter(param => !searchParams.get(param));
    if (missingParams.length > 0) {
      loadingContext.contentDiffLoadingFinishedWithError(`Following parameters are missing: [${missingParams.join(", ")}]`);
      return;
    }

    let ignore = false; // guard against a superseded request overwriting docsData with stale results
    diffService.sendDocumentsContentDiffRequest(searchParams, uuidv4(), loadingContext)
        .then((data) => {
          if (!ignore) {
            // A new comparison has its own blocks: a selection of the previous one must not stay hidden in the registry
            mergingContext.resetRegistry();
            setDocsData(data);
          }
        },
        // Error already surfaced via loadingContext; swallow only the request rejection.
        () => {});
    return () => {
      ignore = true;
    };
  }, [searchParams]);

  useEffect(() => {
    context.state.setDiffsExist(Boolean(docsData?.pairedContentAnchors?.some(anchorsPair => containsDiff(anchorsPair))));
  }, [docsData]);

  useEffect(() => {
    // selectAllTrigger of 0 value is initial value which should be ignored
    if (mergingContext.selectAllTrigger > 0) {
      docsData.pairedContentAnchors.forEach((pair, index) => CONTENT_POSITIONS.forEach(contentPosition =>
          contentBlocks(pair, contentPosition).forEach(block => mergingContext.setPairSelected(
              blockSelectionIndex(index, contentPosition, block), blockSelection(pair, contentPosition, block), mergingContext.selectAll))));
    }
  }, [mergingContext.selectAllTrigger]);

  // An anchor of one document only, e.g. a work item without a counterpart, is a difference of the documents' structure.
  // It has no text to merge, so it counts only for the "No differences" notice, not for the selection.
  const isUnpaired = (anchorsPair) => !anchorsPair.leftAnchor || !anchorsPair.rightAnchor;

  const containsDiff = (anchorsPair) => {
    return CONTENT_POSITIONS.some(contentPosition => contentBlocks(anchorsPair, contentPosition).length > 0);
  };

  const mergeCallback = (direction) => {
    setMergeInProgress(true);
    diffService.sendDocumentsContentMergeRequest(searchParams, direction, loadingContext, mergingContext, docsData, context.state.preserveComments)
        .then((data) => {
          setMergeReport(data.mergeReport);
          setMergeDeniedWarning(!data.success && data.targetModuleHasStructuralChanges);
          setSourceChangedWarning(!data.success && data.sourceModuleHasStructuralChanges);
          setMergeNotAuthorizedWarning(!data.success && data.mergeNotAuthorized);
          setMergingContentNotPossible(!data.success && data.mergingContentNotPossible);
          setMergeReportModalVisible(true);
        })
        .catch((error) => {
          console.log(error);
          setMergeError(error && (typeof error === 'string' || error instanceof String) && !error.includes("<html")
              ? error : "Error occurred merging selected fields, please contact system administrator to diagnose the problem");
          setMergeErrorModalVisible(true);
        }).finally(() => setMergeInProgress(false));
  };

  const setMergeReportModalVisibleAndReloadIfNeeded = (visible) => {
    setMergeReportModalVisible(visible);
    if (!visible) {
      location.reload();
    }
  };

  if (loadingContext.contentDiffLoading) return <Loading message="Loading content diff" />;

  if (loadingContext.contentDiffLoadingError || !docsData || !docsData.leftDocument || !docsData.rightDocument) {
    return <AppAlert title="Error occurred loading diff data!"
                     message={loadingContext.contentDiffLoadingError && !loadingContext.contentDiffLoadingError.includes("<html")
                         ? loadingContext.contentDiffLoadingError
                         : "Data wasn't loaded, please contact system administrator to diagnose the problem"} />;
  }

  return <div id="diff-body" className={diffBodyClassName}>
    <div className={`header container-fluid g-0 sticky-top ${context.state.headerPinned ? "pinned" : ""}`}>

      <ComparisonHeader
          source={[enclosingCollections
              ? <CollectionHeader collection={enclosingCollections.leftCollection} side={DIFF_SIDES.LEFT} />
              : <DocumentProjectHeader document={docsData.leftDocument} side={DIFF_SIDES.LEFT} />,
            <DocumentSpaceHeader document={docsData.leftDocument} side={DIFF_SIDES.LEFT}/>,
            <DocumentTitleHeader document={docsData.leftDocument} side={DIFF_SIDES.LEFT}/>]}
          target={[enclosingCollections
              ? <CollectionHeader collection={enclosingCollections.rightCollection} side={DIFF_SIDES.RIGHT} />
              : <DocumentProjectHeader document={docsData.rightDocument} side={DIFF_SIDES.RIGHT} />,
            <DocumentSpaceHeader document={docsData.rightDocument} side={DIFF_SIDES.RIGHT}/>,
            <DocumentTitleHeader document={docsData.rightDocument} side={DIFF_SIDES.RIGHT}/>]}
          swapButton={<SwapDocumentsButton clearedSelection="pairs" onClick={swapDocuments} />} />

      <MergePane leftContext={docsData.leftDocument} rightContext={docsData.rightDocument}  diff_type={DiffTypes.DOCUMENTS_CONTENT_DIFF}
                 mergingContext={mergingContext} mergeCallback={mergeCallback} loadingContext={loadingContext}
                 noDifferences={context.state.dataLoaded && !docsData.pairedContentAnchors.some(pair => containsDiff(pair) || isUnpaired(pair))} />
    </div>

    <ErrorsOverlay loadingContext={loadingContext}/>
    <MergeInProgressOverlay mergeInProgress={mergeInProgress}/>

    <Modal title="Merge error" cancelButtonTitle="Close" visible={mergeErrorModalVisible} setVisible={setMergeErrorModalVisible} className="modal-md error">
      <p>{mergeError}</p>
    </Modal>

    <MergeResultModal visible={mergeReportModalVisible} visibilityCallback={setMergeReportModalVisibleAndReloadIfNeeded}
                      mergeDeniedWarning={mergeDeniedWarning} sourceChangedWarning={sourceChangedWarning} mergeNotAuthorizedWarning={mergeNotAuthorizedWarning}
                      mergingContentNotPossible={mergingContentNotPossible} mergeReport={mergeReport} />

    {docsData.pairedContentAnchors.map((pair, index) => {
      return <ContentAnchorsDiff key={index} anchorsPair={pair} currentIndex={index} mergingContext={mergingContext} />
    })}
  </div>;
}
