import { type ComponentType, type ReactNode, useContext, useEffect, useRef, useState } from 'react';
import * as DiffTypes from '@/DiffTypes';
import AppAlert from '@/components/AppAlert';
import AppContext from '@/components/AppContext';
import ComparisonHeader from '@/components/ComparisonHeader';
import ErrorsOverlay from '@/components/ErrorsOverlay';
import JsModal from '@/components/Modal';
import SwapDocumentsButton from '@/components/SwapDocumentsButton';
import CollectionHeader from '@/components/collections/CollectionHeader';
import { DIFF_SIDES } from '@/components/diff/DiffLeaf';
import { DocumentSpaceHeader, DocumentTitleHeader } from '@/components/documents/DocumentHeader';
import DocumentProjectHeader from '@/components/documents/DocumentProjectHeader';
import LayoutPairDiff, { type LayoutSelectionState } from '@/components/documents/layout/LayoutPairDiff';
import {
  type LayoutSelection,
  type LayoutsPair,
  pairDiffers,
  selectableItems,
  selectionIndex,
} from '@/components/documents/layout/layoutDiff';
import Loading from '@/components/loading/Loading';
import ProgressBar from '@/components/loading/ProgressBar';
import useLoadingContext from '@/components/loading/useLoadingContext';
import MergeInProgressOverlay from '@/components/merge/MergeInProgressOverlay';
import JsMergePane from '@/components/merge/MergePane';
import JsMergeResultModal from '@/components/merge/MergeResultModal';
import { useMergingContext } from '@/components/merge/useMergingContext';
import useEmbedReporter from '@/embed/useEmbedReporter';
import { useDataSearchParams } from '@/router/navigation';
import useDiffService from '@/services/useDiffService';
import useDiffBodyClassName from '@/utils/useDiffBodyClassName';
import useSwapDocuments from '@/utils/useSwapDocuments';

// The viewer's JS components have no types: TypeScript takes each prop they destructure as required.
// These are the props a layout diff passes.
const Modal = JsModal as ComponentType<{
  title: string;
  cancelButtonTitle: string;
  visible: boolean;
  setVisible: (visible: boolean) => void;
  className: string;
  children: ReactNode;
}>;
const MergeResultModal = JsMergeResultModal as ComponentType<{
  visible: boolean;
  visibilityCallback: (visible: boolean) => void;
  mergeDeniedWarning: boolean;
  sourceChangedWarning: boolean;
  mergeNotAuthorizedWarning: boolean;
  targetNotModifiableWarning: boolean;
  mergeReport: Record<string, unknown>;
}>;
const MergePane = JsMergePane as ComponentType<{
  rightContext: Record<string, unknown>;
  diff_type: number;
  mergingContext: unknown;
  mergeCallback: (direction: number) => void;
  loadingContext: unknown;
  noDifferences: boolean;
}>;

const REQUIRED_PARAMS = [
  'sourceProjectId',
  'sourceSpaceId',
  'sourceDocument',
  'targetProjectId',
  'targetSpaceId',
  'targetDocument',
];

interface ViewerContext {
  state: {
    headerPinned: boolean;
    dataLoaded: boolean;
    diffsExist: boolean;
    setDiffsExist: (exist: boolean) => void;
    setIndividualFieldsSelection: (individual: boolean) => void;
  };
}

interface LayoutDiffData {
  leftDocument: Record<string, unknown>;
  rightDocument: Record<string, unknown>;
  pairedLayouts: LayoutsPair[];
}

interface MergeResultData {
  success: boolean;
  mergeReport: Record<string, unknown>;
  targetModuleHasStructuralChanges: boolean;
  sourceModuleHasStructuralChanges: boolean;
  mergeNotAuthorized: boolean;
  targetModuleNotModifiable: boolean;
}

interface LayoutDiffProps {
  enclosingCollections?: { leftCollection: unknown; rightCollection: unknown };
}

/**
 * The "Layout" mode of the documents diff: the work item layouts of both documents (Document > Work Item Presentation),
 * paired by work item type. A layout diff loads in one request, as a fields diff does, so it reports its loading
 * through the same state of the loading context.
 */
export default function DocumentsLayoutDiff({ enclosingCollections }: LayoutDiffProps) {
  const context = useContext(AppContext) as unknown as ViewerContext;
  const searchParams = useDataSearchParams();
  const diffBodyClassName = useDiffBodyClassName();
  const diffService = useDiffService();
  const swapDocuments = useSwapDocuments();

  const loadingContext = useLoadingContext();
  useEmbedReporter(loadingContext);
  const mergingContext = useMergingContext({});

  const [layoutData, setLayoutData] = useState<LayoutDiffData | null>(null);
  const [mergeInProgress, setMergeInProgress] = useState(false);
  const [mergeError, setMergeError] = useState('');
  const [mergeErrorModalVisible, setMergeErrorModalVisible] = useState(false);
  const [mergeReport, setMergeReport] = useState<Record<string, unknown>>({});
  const [mergeDeniedWarning, setMergeDeniedWarning] = useState(false);
  const [sourceChangedWarning, setSourceChangedWarning] = useState(false);
  const [mergeNotAuthorizedWarning, setMergeNotAuthorizedWarning] = useState(false);
  const [targetNotModifiableWarning, setTargetNotModifiableWarning] = useState(false);
  const [mergeReportModalVisible, setMergeReportModalVisible] = useState(false);
  const latestRequestRef = useRef(0);

  const loadDiff = () => {
    // A superseded request must not overwrite the state with stale results
    const requestId = ++latestRequestRef.current;
    diffService.sendDocumentsLayoutDiffRequest(searchParams, loadingContext).then(
      (data: LayoutDiffData) => {
        if (requestId !== latestRequestRef.current) {
          return;
        }
        // A new comparison has its own differences: a selection of the previous one must not stay in the registry
        mergingContext.resetRegistry();
        data.pairedLayouts
          .flatMap(selectableItems)
          .forEach((selection) => mergingContext.setPairSelected(selectionIndex(selection), selection, false));
        setLayoutData(data);
        context.state.setDiffsExist(data.pairedLayouts.some(pairDiffers));
      },
      // The error is already shown through the loading context
      () => {},
    );
  };

  useEffect(() => {
    const missingParams = REQUIRED_PARAMS.filter((param) => !searchParams.get(param));
    if (missingParams.length > 0) {
      loadingContext.fieldsDiffLoadingFinishedWithError(
        `Following parameters are missing: [${missingParams.join(', ')}]`,
      );
      return;
    }
    // Only a fields diff of work items selects single fields
    context.state.setIndividualFieldsSelection(false);
    loadDiff();
  }, [searchParams]);

  useEffect(() => {
    // 0 is the initial value of the trigger, not a request to select
    if (mergingContext.selectAllTrigger > 0 && layoutData) {
      layoutData.pairedLayouts
        .flatMap(selectableItems)
        .forEach((selection) =>
          mergingContext.setPairSelected(selectionIndex(selection), selection, mergingContext.selectAll),
        );
    }
  }, [mergingContext.selectAllTrigger]);

  const selectionState: LayoutSelectionState = {
    isSelected: (selection: LayoutSelection) => mergingContext.isIndexSelected(selectionIndex(selection)),
    toggle: (selection: LayoutSelection) => {
      const index = selectionIndex(selection);
      mergingContext.setPairSelected(index, selection, !mergingContext.isIndexSelected(index));
    },
  };

  const mergeCallback = (direction: number) => {
    setMergeInProgress(true);
    diffService
      .sendDocumentsLayoutMergeRequest(searchParams, direction, mergingContext, layoutData)
      .then((data: MergeResultData) => {
        setMergeReport(data.mergeReport);
        setMergeDeniedWarning(!data.success && data.targetModuleHasStructuralChanges);
        setSourceChangedWarning(!data.success && data.sourceModuleHasStructuralChanges);
        setMergeNotAuthorizedWarning(!data.success && data.mergeNotAuthorized);
        setTargetNotModifiableWarning(!data.success && data.targetModuleNotModifiable);
        setMergeReportModalVisible(true);
      })
      .catch((error: unknown) => {
        setMergeError(
          typeof error === 'string' && !error.includes('<html')
            ? error
            : 'Error occurred merging selected layout differences, please contact system administrator to diagnose the problem',
        );
        setMergeErrorModalVisible(true);
      })
      .finally(() => setMergeInProgress(false));
  };

  const setMergeReportModalVisibleAndReload = (visible: boolean) => {
    setMergeReportModalVisible(visible);
    if (!visible) {
      loadDiff();
    }
  };

  if (loadingContext.fieldsDiffLoading) return <Loading message="Loading layout diff" />;

  const loadingError = loadingContext.fieldsDiffLoadingError as string | null;
  if (loadingError || !layoutData || !layoutData.leftDocument || !layoutData.rightDocument) {
    return (
      <AppAlert
        title="Error occurred loading diff data!"
        message={
          loadingError && !loadingError.includes('<html')
            ? loadingError
            : "Data wasn't loaded, please contact system administrator to diagnose the problem"
        }
      />
    );
  }

  return (
    <div id="diff-body" className={diffBodyClassName}>
      <div className={`header container-fluid g-0 sticky-top ${context.state.headerPinned ? 'pinned' : ''}`}>
        <ComparisonHeader
          source={[
            enclosingCollections ? (
              <CollectionHeader collection={enclosingCollections.leftCollection} side={DIFF_SIDES.LEFT} />
            ) : (
              <DocumentProjectHeader document={layoutData.leftDocument} side={DIFF_SIDES.LEFT} />
            ),
            <DocumentSpaceHeader document={layoutData.leftDocument} side={DIFF_SIDES.LEFT} />,
            <DocumentTitleHeader document={layoutData.leftDocument} side={DIFF_SIDES.LEFT} />,
          ]}
          target={[
            enclosingCollections ? (
              <CollectionHeader collection={enclosingCollections.rightCollection} side={DIFF_SIDES.RIGHT} />
            ) : (
              <DocumentProjectHeader document={layoutData.rightDocument} side={DIFF_SIDES.RIGHT} />
            ),
            <DocumentSpaceHeader document={layoutData.rightDocument} side={DIFF_SIDES.RIGHT} />,
            <DocumentTitleHeader document={layoutData.rightDocument} side={DIFF_SIDES.RIGHT} />,
          ]}
          swapButton={<SwapDocumentsButton clearedSelection="layout" onClick={swapDocuments} />}
        />

        <ProgressBar loadingContext={loadingContext} />
        <MergePane
          rightContext={layoutData.rightDocument}
          diff_type={DiffTypes.DOCUMENTS_LAYOUT_DIFF}
          mergingContext={mergingContext}
          mergeCallback={mergeCallback}
          loadingContext={loadingContext}
          noDifferences={context.state.dataLoaded && !context.state.diffsExist}
        />
      </div>

      <ErrorsOverlay loadingContext={loadingContext} />
      <MergeInProgressOverlay mergeInProgress={mergeInProgress} />

      <Modal
        title="Merge error"
        cancelButtonTitle="Close"
        visible={mergeErrorModalVisible}
        setVisible={setMergeErrorModalVisible}
        className="modal-md error"
      >
        <p>{mergeError}</p>
      </Modal>

      <MergeResultModal
        visible={mergeReportModalVisible}
        visibilityCallback={setMergeReportModalVisibleAndReload}
        mergeDeniedWarning={mergeDeniedWarning}
        sourceChangedWarning={sourceChangedWarning}
        mergeNotAuthorizedWarning={mergeNotAuthorizedWarning}
        targetNotModifiableWarning={targetNotModifiableWarning}
        mergeReport={mergeReport}
      />

      {layoutData.pairedLayouts.length === 0 && (
        <p className="layout-none">Neither document configures a work item layout.</p>
      )}
      {layoutData.pairedLayouts.map((pair) => (
        <LayoutPairDiff key={pair.typeId} pair={pair} selectionState={selectionState} />
      ))}
    </div>
  );
}
