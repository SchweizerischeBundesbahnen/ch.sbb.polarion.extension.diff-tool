import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  ConfigurationButtons,
  ConfigurationsPane,
  type ConfigurationsPaneHandle,
  PageLayout,
  type Revision,
  RevisionsTable,
  getProjectIdFromScope,
  getScope,
  useConfirm,
} from '@sbb-polarion/react-sbb-polarion';
import { toast } from 'sonner';
import useRemote from '../../services/useRemote';
import useSettings from '../../services/useSettings';
import FieldsTransferList from '../components/FieldsTransferList';
import type { DiffField, DocumentField, FieldsDiffModel, WorkItemField } from '../types';
import useSelectedConfiguration from '../useSelectedConfiguration';

/** The settings feature, as `FieldsDiffSettings.FEATURE_NAME` registers it. */
export const FIELDS_DIFF_FEATURE = 'fields-diff';

/**
 * A document field in the shape the transfer list shows: the document types go where a work item field
 * has its type, and no type ID, since a document field is identified by its key alone.
 */
function toListField(field: DocumentField): WorkItemField {
  const types = field.documentTypes ?? [];
  return { key: field.key, name: field.name, wiTypeName: types.length > 0 ? types.join(', ') : undefined };
}

/**
 * Which custom document fields the "Fields" comparison diffs and merges. The list is a whitelist: a field
 * which is not selected takes no part, and a configuration with none selected compares nothing.
 */
export default function FieldsDiffConfigurationsPage() {
  const scope = getScope();
  const projectId = getProjectIdFromScope(scope);
  const { sendRequest } = useRemote();
  const settings = useSettings<FieldsDiffModel>(FIELDS_DIFF_FEATURE);
  const { confirm, confirmDialog } = useConfirm();

  const [fields, setFields] = useState<DocumentField[]>([]);
  const [diffFields, setDiffFields] = useState<string[]>([]);
  const { selectedConfiguration, selectConfiguration, whileSelected } = useSelectedConfiguration();
  const [editingName, setEditingName] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [revisionsShown, setRevisionsShown] = useState(false);
  const [revisionsToken, setRevisionsToken] = useState(0);
  const paneRef = useRef<ConfigurationsPaneHandle>(null);

  // The project's document fields. Loaded once - they do not depend on which configuration is selected.
  useEffect(() => {
    if (!projectId) {
      setLoadError('This page must be opened in a project scope.');
      return;
    }
    let cancelled = false;
    (async () => {
      try {
        const response = await sendRequest({
          method: 'GET',
          url: `/projects/${encodeURIComponent(projectId)}/document-fields`,
        });
        if (!response.ok) {
          throw new Error(`Loading document fields failed (HTTP ${response.status})`);
        }
        const loaded = (await response.json()) as DocumentField[];
        if (!cancelled) {
          setFields(loaded);
          setLoadError(null);
        }
      } catch (error) {
        if (!cancelled) {
          setLoadError((error as Error).message);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [sendRequest, projectId]);

  const applyModel = useCallback((loaded: FieldsDiffModel) => {
    setDiffFields(loaded.diffFields ?? []);
  }, []);

  const listFields = useMemo(() => fields.map(toListField), [fields]);
  const selected: DiffField[] = useMemo(() => diffFields.map((key) => ({ key: key })), [diffFields]);

  const save = async () => {
    if (!selectedConfiguration) {
      return;
    }
    try {
      await settings.saveContent(selectedConfiguration, scope, { diffFields: diffFields });
      setRevisionsToken((token) => token + 1);
      paneRef.current?.reloadNames();
      toast.success('Settings saved');
    } catch (error) {
      toast.error(`Settings not saved: ${(error as Error).message}`);
    }
  };

  const reload = async () => {
    if (!selectedConfiguration) {
      return;
    }
    await whileSelected(
      () => settings.loadContent(selectedConfiguration, scope),
      (loaded) => {
        applyModel(loaded);
        setLoadError(null);
      },
      (error) => setLoadError(error.message),
    );
  };

  const cancel = async () => {
    if (await confirm('Are you sure you want to cancel editing and revert all changes made?')) {
      void reload();
    }
  };

  const revertToDefault = async () => {
    if (!(await confirm('Are you sure you want to return the default value?'))) {
      return;
    }
    // Fills the form only; nothing is persisted until Save.
    await whileSelected(
      () => settings.loadDefaultContent(),
      (loaded) => {
        applyModel(loaded);
        toast.info('Reverted to default values. Save to apply.');
      },
      (error) => toast.error(error.message),
    );
  };

  const revertToRevision = async (revision: Revision) => {
    if (!selectedConfiguration) {
      return;
    }
    await whileSelected(
      () => settings.loadContent(selectedConfiguration, scope, revision.name),
      (loaded) => {
        applyModel(loaded);
        toast.info(`Loaded revision ${revision.name}. Save to apply.`);
      },
      (error) => toast.error(error.message),
    );
  };

  return (
    <PageLayout title="Fields Diff Configurations">
      {loadError && <div className="alert alert-error">{loadError}</div>}

      <ConfigurationsPane<FieldsDiffModel>
        ref={paneRef}
        scope={scope}
        service={settings}
        cookieKey="selected-configuration-fields-diff"
        label="configuration"
        onContentLoaded={applyModel}
        onSelectedChange={selectConfiguration}
        onEditingNameChange={setEditingName}
      />

      <div className={`diff-settings${editingName ? ' dimmed' : ''}`}>
        <p id="documents-fields-hint">
          Only the selected custom fields of documents are compared and merged. With no field selected, nothing is
          compared.
        </p>
        <FieldsTransferList
          fields={listFields}
          selected={selected}
          onChange={(changed) => setDiffFields(changed.map((field) => field.key))}
        />
      </div>

      <ConfigurationButtons
        onSave={() => void save()}
        onCancel={() => void cancel()}
        onRevertToDefault={() => void revertToDefault()}
        onToggleRevisions={() => setRevisionsShown((shown) => !shown)}
        revisionsShown={revisionsShown}
      />

      {confirmDialog}

      {revisionsShown && selectedConfiguration && (
        <RevisionsTable
          name={selectedConfiguration}
          scope={scope}
          reloadToken={revisionsToken}
          loadRevisions={settings.loadRevisions}
          onRevert={(revision) => void revertToRevision(revision)}
        />
      )}
    </PageLayout>
  );
}
