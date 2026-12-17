import {useContext, useEffect, useMemo, useState} from "react";
import AppContext from "@/components/AppContext";
import {useDataSearchParams} from "@/router/navigation";
import useDiffBodyClassName from "@/utils/useDiffBodyClassName";
import {FontAwesomeIcon} from "@fortawesome/react-fontawesome";
import {faSquarePlus} from "@fortawesome/free-solid-svg-icons";
import Loading from "@/components/loading/Loading";
import AppAlert from "@/components/AppAlert";
import useDiffService from "@/services/useDiffService";
import {responseError} from "@/services/responseError";
import DocumentsDiff from "@/components/documents/DocumentsDiff";
import {DocumentSpaceHeader, DocumentTitleHeader} from "@/components/documents/DocumentHeader";
import {SearchableSelect} from "@sbb-polarion/react-sbb-polarion";
import CollectionHeader from "@/components/collections/CollectionHeader";
import ComparisonHeader from "@/components/ComparisonHeader";
import useRemote from "@/services/useRemote";
import Modal from "@/components/Modal";
import DocumentsFieldsDiff from "@/components/documents/DocumentsFieldsDiff";
import DocumentsContentDiff from "@/components/documents/DocumentsContentDiff";
import DocumentsLayoutDiff from "@/components/documents/DocumentsLayoutDiff";
import {DIFF_SIDES} from "@/components/diff/DiffLeaf";

const REQUIRED_PARAMS = ['sourceProjectId', 'sourceCollectionId', 'targetProjectId', 'targetCollectionId'];

export default function CollectionsDiff() {
  const context = useContext(AppContext);
  const searchParams = useDataSearchParams();
  const diffBodyClassName = useDiffBodyClassName();
  const diffService = useDiffService();
  const remote = useRemote();

  // Derived from the query string, not frozen in state: the page is opened without a source document
  // and ControlPane pushes 'sourceSpaceId'/'sourceDocument' once the paired documents are known.
  const compareAsWorkItems = useMemo(() => searchParams.get('compareAs') === 'Workitems', [searchParams]);
  const compareAsFields = useMemo(() => searchParams.get('compareAs') === 'Fields', [searchParams]);
  const compareAsLayout = useMemo(() => searchParams.get('compareAs') === 'Layout', [searchParams]);
  const [loading, setLoading] = useState(true);
  const [loadingError, setLoadingError] = useState(null);
  const [collectionsData, setCollectionsData] = useState({});
  const leftDocumentLocationPath = useMemo(() => searchParams.has("sourceSpaceId") && searchParams.has("sourceDocument")
      ? `${searchParams.get("sourceSpaceId")}/${searchParams.get("sourceDocument")}` : "", [searchParams]);
  const [selectedDocumentsPair, setSelectedDocumentsPair] = useState(null);
  const [targetConfigurations, setTargetConfigurations] = useState([]);
  const [targetConfigurationModalVisible, setTargetConfigurationModalVisible] = useState(false);
  const [selectedTargetConfiguration, setSelectedTargetConfiguration] = useState(searchParams.get("config") || 'Default');
  const [documentCreationInProgress, setDocumentCreationInProgress] = useState(false);
  const [documentCreationError, setDocumentCreationError] = useState(null);
  const [documentCreated, setDocumentCreated] = useState(false);

  useEffect(() => {
    const missingParams = REQUIRED_PARAMS.filter(param => !searchParams.get(param));
    if (missingParams.length > 0) {
      setLoading(false);
      setLoadingError(`Following parameters are missing: [${missingParams.join(", ")}]`);
      return;
    }

    diffService.sendCollectionsDiffRequest(searchParams)
        .then((data) => {
          setCollectionsData(data);
          context.state.setPairedDocuments(data.pairedDocuments);
          setLoading(false);
          context.state.setDataLoaded(true);
        }).catch((error) => {
          setLoading(false);
          setLoadingError(error);
        });

    remote.sendRequest({
      method: "GET",
      url: `/settings/diff/names?scope=project/${searchParams.get("targetProjectId")}/`,
      contentType: "text/html"
    }).then(async response => {
      if (!response.ok) {
        throw await responseError(response);
      }
      return response.text();
    }).then(data => {
      setTargetConfigurations(JSON.parse(data).map(setting => setting.name));
    }).catch(error => {
      alert("Error occurred loading setting names of target project" + (error && error.message ? ": " + error.message : ""));
    });
  }, []);

  useEffect(() => {
    if (leftDocumentLocationPath && context.state.pairedDocuments && context.state.pairedDocuments.length > 0) {
      const selectedDocumentsPair = leftDocumentLocationPath && context.state.pairedDocuments.find(documentsPair => documentsPair.leftDocument.locationPath === leftDocumentLocationPath);
      if (selectedDocumentsPair) {
        setSelectedDocumentsPair(selectedDocumentsPair);
      }
    }
  }, [leftDocumentLocationPath, context.state.pairedDocuments]);

  const createTargetDocument = (targetConfiguration) => {
    setDocumentCreationError(null);
    setDocumentCreationInProgress(true);
    diffService.sendCreateTargetDocumentRequest(selectedDocumentsPair.leftDocument, collectionsData.rightCollection.projectId, targetConfiguration, searchParams.get('linkRole'))
        .then(() => {
          setDocumentCreated(true);
        })
        .catch((error) => {
          console.log(error);
          setDocumentCreationError(error && (typeof error === 'string' || error instanceof String) && !error.includes("<html")
              ? error : "Error occurred creating target document, please contact system administrator to diagnose the problem");
        }).finally(() => setDocumentCreationInProgress(false));
  };

  if (loading) return <Loading message="Loading Collections content" />;

  if (loadingError || !collectionsData || !collectionsData.leftCollection || !collectionsData.rightCollection || !collectionsData.pairedDocuments) {
    return <AppAlert title="Error occurred loading diff data!"
                     message={loadingError && !loadingError.includes("<html")
                      ? loadingError
                      : "Data wasn't loaded, please contact system administrator to diagnose the problem"} />;
  }

  if (!selectedDocumentsPair) {
    return <AppAlert title="No source document selected"
                     message="Please, select source document in side pane first" />;
  }

  if (!selectedDocumentsPair.rightDocument) {
    return <div id="diff-body" className={diffBodyClassName}>
      <div className={`header container-fluid g-0 sticky-top ${context.state.headerPinned ? "pinned" : ""}`}>
        <ComparisonHeader
            source={[<CollectionHeader collection={collectionsData.leftCollection} side={DIFF_SIDES.LEFT} />,
              <DocumentSpaceHeader document={selectedDocumentsPair.leftDocument} side={DIFF_SIDES.LEFT}/>,
              <DocumentTitleHeader document={selectedDocumentsPair.leftDocument} side={DIFF_SIDES.LEFT}/>]}
            target={[<CollectionHeader collection={collectionsData.rightCollection} side={DIFF_SIDES.RIGHT} />,
              <div className="missing-counterpart">
                No counterpart document in target collection. Do you want to create it?
                <button className="btn btn-secondary btn-xs create-document-button" onClick={() => setTargetConfigurationModalVisible(true)} data-testid="create-document-button">
                  <FontAwesomeIcon icon={faSquarePlus} style={{ color: "#189418", marginRight: "4px", fontWeight: "600" }}/> Create document
                </button>
              </div>]} />
      </div>
      <Modal title="Choose document configuration" visible={targetConfigurationModalVisible} setVisible={setTargetConfigurationModalVisible} className="modal-md"
             cancelButtonTitle="Cancel" actionButtonTitle="Create Document" actionButtonHandler={() => {
               setTargetConfigurationModalVisible(false);
               createTargetDocument(selectedTargetConfiguration);
             }
      } testId={"target-configuration-modal"}>
        <p>To create target document please choose configuration with which it should be created:</p>
        <div style={{
          display: "flex",
          alignItems: "center",
          columnGap: "20px"
        }} className="select-set">
          <label htmlFor="target-configuration">
            Available configurations:
          </label>
          <SearchableSelect id="target-configuration" value={selectedTargetConfiguration}
                            onChange={setSelectedTargetConfiguration} searchable={false}
                            options={targetConfigurations.map((configuration) => ({id: configuration, name: configuration}))} />
        </div>
      </Modal>
      {documentCreationInProgress && <Loading message="Creating target document"/>}
      {documentCreationError
          && <AppAlert title="Error occurred creating target document!"
                       message={documentCreationError.includes("already exists")
                           ? documentCreationError + ". Please add the document to the target collection manually and repeat comparison."
                           : documentCreationError}/>}
      {documentCreated && <AppAlert title="Target document successfully created"
                                    message="Target document successfully created. Please, add it manually to target collection and repeat comparison."/>}
    </div>;
  }

  if (compareAsWorkItems) {
    return <DocumentsDiff enclosingCollections={collectionsData} />;
  } else if (compareAsFields) {
    return <DocumentsFieldsDiff enclosingCollections={collectionsData} />;
  } else if (compareAsLayout) {
    return <DocumentsLayoutDiff enclosingCollections={collectionsData} />;
  } else {
    return <DocumentsContentDiff enclosingCollections={collectionsData} />;
  }
}
