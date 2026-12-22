import { useCallback, useRef, useState } from 'react';

/**
 * The configuration selected in a page's ConfigurationsPane, with a guard for the requests the page makes
 * for it. A page fills its form from such a request (Cancel, Default, a revision). If the administrator
 * selects another configuration before the response arrives, the response belongs to the configuration
 * left behind: applied, it would fill the form of the new one, and Save would write it there.
 *
 * `whileSelected` runs such a request. It hands the result, or the error, on only if the selection is still
 * the one the request was made for, and drops it otherwise.
 */
export default function useSelectedConfiguration() {
  const [selectedConfiguration, setSelectedConfiguration] = useState<string | null>(null);
  // Counts selection changes, so that leaving a configuration and coming back to it also outdates a request.
  // The pane may report the same name again (after a save, say), which changes nothing.
  const selections = useRef(0);
  const lastSelected = useRef<string | null>(null);

  const selectConfiguration = useCallback((name: string | null) => {
    if (name !== lastSelected.current) {
      lastSelected.current = name;
      selections.current += 1;
    }
    setSelectedConfiguration(name);
  }, []);

  const whileSelected = useCallback(
    async <T>(load: () => Promise<T>, onLoaded: (loaded: T) => void, onFailed: (error: Error) => void) => {
      const selection = selections.current;
      try {
        const loaded = await load();
        if (selection === selections.current) {
          onLoaded(loaded);
        }
      } catch (error) {
        if (selection === selections.current) {
          onFailed(error as Error);
        }
      }
    },
    [],
  );

  return { selectedConfiguration, selectConfiguration, whileSelected };
}
