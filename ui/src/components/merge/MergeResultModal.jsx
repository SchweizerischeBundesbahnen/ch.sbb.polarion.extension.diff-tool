import Modal from "@/components/Modal";
import {useState} from "react";

export default function MergeResultModal({visible, visibilityCallback, mergeDeniedWarning, sourceChangedWarning, structuralChangesWarning, mergeNotAuthorizedWarning, targetNotModifiableWarning, mergingContentNotPossible, mergeReport}) {

  const [mergeLogsVisible, setMergeLogsVisible] = useState(false);

  const onClose = () => {
    setMergeLogsVisible(false);
  };

  return (
      <Modal title="Merge Report" cancelButtonTitle="Close" visible={visible}
             setVisible={visibilityCallback} className="modal-xl" onClose={onClose} testId="merge-result-modal">
        <div style={{
          marginBottom: "10px"
        }}>
          {mergeDeniedWarning && <p data-testid="merge-aborted">Merge was aborted because some structural changes were done in target document meanwhile.</p>}
          {sourceChangedWarning && <p data-testid="merge-aborted-source-changed">Merge was aborted because the source document was changed meanwhile.</p>}
          {mergeNotAuthorizedWarning && <p data-testid="merge-not-authorized">You are not authorized to execute such merge request.</p>}
          {targetNotModifiableWarning && <p data-testid="merge-target-not-modifiable">Your permissions in Polarion do not allow you to change the target document.</p>}
          {mergingContentNotPossible && <p data-testid="merge-not-possible">We couldn't match paragraphs to or from which merge should be done. Please bring into the line documents structure before merging the content.</p>}
          {!mergeNotAuthorizedWarning && !targetNotModifiableWarning && !mergeDeniedWarning && !sourceChangedWarning && !mergingContentNotPossible && mergeReport &&
              <>
                <p data-testid="merge-completed-with-result">
                  Merge operation completed with following result:
                </p>
                <ul>
                  {mergeReport.created?.length > 0 && <li><strong>{mergeReport.created.length}</strong> items were created.</li>}
                  {mergeReport.copied?.length > 0 && <li><strong>{mergeReport.copied.length}</strong> items were copied.</li>}
                  {mergeReport.deleted?.length > 0 && <li><strong>{mergeReport.deleted.length}</strong> items were deleted.</li>}
                  {mergeReport.modified?.length > 0 && <li>Content of <strong>{mergeReport.modified.length}</strong> items were modified.</li>}
                  {mergeReport.moved?.length > 0 && <li><strong>{mergeReport.moved.length}</strong> items were moved (structural changes).</li>}
                  {mergeReport.moveFailed?.length > 0 && <li><strong>{mergeReport.moveFailed.length}</strong> items were not moved because target document
                    does not contain destination chapter. Please, merge first parent nodes of mentioned work items.</li>}
                  {mergeReport.conflicted?.length > 0 && <li><strong>{mergeReport.conflicted.length}</strong> items were not merged because of concurrent modifications.</li>}
                  {mergeReport.prohibited?.length > 0 && <li><strong>{mergeReport.prohibited.length}</strong> items were not merged because such operation is logically prohibited.</li>}
                  {mergeReport.creationFailed?.length > 0 && <li><strong>{mergeReport.creationFailed.length}</strong> items were not merged because work items referenced in source document
                    do not have counterparts in target project.</li>}
                  {mergeReport.detached?.length > 0 && <li><strong>{mergeReport.detached.length}</strong> items were moved out of documents.</li>}
                  {mergeReport.warnings?.length > 0 && <li><strong>{mergeReport.warnings.length}</strong> warnings.</li>}
                </ul>
                {mergeReport.logs && !mergeLogsVisible && <p><button type="button" className="btn btn-link p-0 align-baseline" data-testid="see-full-log" onClick={() => setMergeLogsVisible(true)}>See full log</button></p>}
                {mergeReport.logs && mergeLogsVisible && <pre style={{
                  padding: "10px",
                  background: "#444",
                  color: "#eee",
                  overflow: "auto",
                  borderRadius: "5px",
                  fontSize: ".8em",
                  height: "400px",
                  textWrap: "wrap"
                }}>{mergeReport.logs}</pre>}
              </>
          }
        </div>
        <div style={{display: !mergeDeniedWarning && structuralChangesWarning ? 'block' : 'none'}} data-testid="structural-changes-warning">
          <p>The target document has just undergone some structural changes, which mean that no more merge actions are allowed using the current state of the view.
            The page will automatically be reloaded to actualize documents state.</p>
        </div>
        <p style={{display: mergeDeniedWarning || sourceChangedWarning || (mergeReport && mergeReport.conflicted && mergeReport.conflicted.length > 0) ? 'block' : 'none'}}>Please, reload the page to actualize the state and try again.</p>
      </Modal>
  );
}
