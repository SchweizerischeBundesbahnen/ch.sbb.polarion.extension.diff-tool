import {useContext, useEffect, useRef, useState} from "react";
import AppContext from "@/components/AppContext";
import useRemote from "@/services/useRemote";

const PAUSED = 0;
const READY = 1;
const FINISHED = 2;

export default function useLoadingContext() {
  const remote = useRemote();
  const appContext = useContext(AppContext);

  const [chunkSize, setChunkSize] = useState(2);
  const [pairsLoading, setPairsLoading] = useState(true); // We consider initial state as pairs loading even prior sending factual request, otherwise view will be undefined
  const [pairsLoadingError, setPairsLoadingError] = useState(null);
  const [pairs, setPairs] = useState([]);
  const [pairsCount, setPairsCount] = useState(0);
  const [loadingRegistry, setLoadingRegistry] = useState(new Map());
  const [loadedDiffs, setLoadedDiffs] = useState(0);
  const [diffsLoadingProgress, setDiffsLoadingProgress] = useState(0);
  const [diffsLoadingErrors, setDiffsLoadingErrors] = useState(false);

  const [fieldsDiffLoading, setFieldsDiffLoading] = useState(true);
  const [fieldsDiffLoadingError, setFieldsDiffLoadingError] = useState(null);

  const [contentDiffLoading, setContentDiffLoading] = useState(true);
  const [contentDiffLoadingError, setContentDiffLoadingError] = useState(null);

  const [reloadMarker, setReloadMarker] = useState(0);

  // Each *LoadingStarted() returns a new loading ID. Only the latest loading may report its end,
  // so a superseded request cannot mark the comparison as loaded while the current one is pending.
  const latestLoadingIdRef = useRef(0);
  const isLatestLoading = (loadingId) => loadingId === latestLoadingIdRef.current;

  useEffect(() => {
    remote
        .sendRequest({
          method: "GET",
          url: `/communication/settings`
        })
        .then(response => response.json())
        .then(json => {
          if (json.chunkSize) {
            setChunkSize(json.chunkSize);
          } else {
            console.warn("chunkSize not found in response");
          }
        })
        .catch(error => {
          console.error("Failed to fetch settings:", error);
        });
  }, []);

  useEffect(() => {
    if (pairs.length > 0) {
      pairsLoadingFinished(pairs);
    }
  }, [chunkSize, pairs]);

  const diffsProgress = () => {
    // While pairs load, the counters still describe the previous pairs, so they say nothing yet
    if (pairsLoading || pairsLoadingError) {
      return 0;
    }
    // A successful pairs request without pairs has no diffs to load, so it is complete
    if (pairsCount === 0) {
      return 100;
    }
    // In case of loading errors we stop further data portions loading that's why consider process as finished (100%)
    return diffsLoadingErrors ? 100 : Math.min(100, Math.floor((loadedDiffs * 100) / pairsCount));
  };
  const progress = diffsProgress();

  useEffect(() => {
    setDiffsLoadingProgress(progress);
    appContext.state.setDataLoaded(!diffsLoadingErrors && progress === 100);
  }, [progress, diffsLoadingErrors]);

  const pairLoadingAllowed = (pairIndex) => {
    return !diffsLoadingErrors && loadingRegistry.get(pairIndex) === READY; // Release data loading if the pair is marked as ready for diffing, but not in case if loading errors happen for other pairs
  };

  const pairsLoadingStarted = () => {
    setPairsLoading(true);
    appContext.state.setDiffsExist(false);
    appContext.state.setDataLoaded(false);
    return ++latestLoadingIdRef.current;
  };

  const pairsLoadingFinished = (pairs) => {
    setPairsLoading(false);
    setLoadedDiffs(0);
    setDiffsLoadingErrors(false);

    const pairsCount = pairs ? pairs.length : 0;
    setPairsCount(pairsCount);

    const loadingRegistry = new Map();
    for (let i = 0; i < pairsCount; i++) {
      loadingRegistry.set(i, i < chunkSize ? READY : PAUSED);
    }
    setLoadingRegistry(loadingRegistry);

    setPairs(pairs);
  };

  const pairsLoadingFinishedWithError = (error) => {
    setPairsLoading(false);
    setPairsLoadingError(error);
  };

  const diffLoadingFinished = (index, error) => {
    setDiffsLoadingErrors(priorErrors => priorErrors || error);
    setLoadedDiffs(priorCount => priorCount + 1);

    loadingRegistry.set(index, FINISHED);
    for (let i = 1; i <= pairsCount; i++) {
      if (loadingRegistry.get(i) === PAUSED) {
        loadingRegistry.set(i, READY);
        break;
      }
    }
  };

  const fieldsDiffLoadingStarted = () => {
    setFieldsDiffLoading(true);
    // A new comparison must not show the error of the previous one
    setFieldsDiffLoadingError(null);
    setDiffsLoadingProgress(0);
    appContext.state.setDiffsExist(false);
    appContext.state.setDataLoaded(false);
    return ++latestLoadingIdRef.current;
  };

  const fieldsDiffLoadingFinished = () => {
    setFieldsDiffLoading(false);
    setDiffsLoadingProgress(100);
    appContext.state.setDataLoaded(true);
  };

  const fieldsDiffLoadingFinishedWithError = (error) => {
    setFieldsDiffLoading(false);
    setFieldsDiffLoadingError(error);
  };

  const contentDiffLoadingStarted = () => {
    setContentDiffLoading(true);
    // A new comparison must not show the error of the previous one
    setContentDiffLoadingError(null);
    setDiffsLoadingProgress(0);
    appContext.state.setDiffsExist(false);
    appContext.state.setDataLoaded(false);
    return ++latestLoadingIdRef.current;
  };

  const contentDiffLoadingFinished = () => {
    setContentDiffLoading(false);
    setDiffsLoadingProgress(100);
    appContext.state.setDataLoaded(true);
  };

  const contentDiffLoadingFinishedWithError = (error) => {
    setContentDiffLoading(false);
    setContentDiffLoadingError(error);
  };

  const resetDiffsLoadingState = (pairs) => {
    setPairs([]);
    appContext.state.setDataLoaded(false);
    appContext.state.setControlPaneExpanded(false);

    setTimeout(() => pairsLoadingFinished(pairs), 100); // Re-initialize state based on passed pairs
  };

  const reload = (indexes) => {
    for (let i = 0; i < indexes.length; i++) {
      loadingRegistry.set(indexes[i], i < chunkSize ? READY : PAUSED);
    }
    setLoadedDiffs(pairs.length - indexes.length);
    setReloadMarker(n => n + 1);
  };

  return {
    pairsLoading,
    pairsLoadingError,
    pairs,
    pairsCount,
    loadedDiffs,
    diffsLoadingProgress,
    diffsLoadingErrors,
    reloadMarker,
    isLatestLoading,
    pairLoadingAllowed,
    pairsLoadingStarted,
    pairsLoadingFinished,
    pairsLoadingFinishedWithError,
    diffLoadingFinished,
    resetDiffsLoadingState,
    reload,

    fieldsDiffLoading,
    fieldsDiffLoadingError,
    fieldsDiffLoadingStarted,
    fieldsDiffLoadingFinished,
    fieldsDiffLoadingFinishedWithError,

    contentDiffLoading,
    contentDiffLoadingError,
    contentDiffLoadingStarted,
    contentDiffLoadingFinished,
    contentDiffLoadingFinishedWithError,

  };
}
