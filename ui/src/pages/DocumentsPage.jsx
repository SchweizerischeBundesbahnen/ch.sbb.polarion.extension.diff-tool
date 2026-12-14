import {useSearchParams} from "@/router/navigation";
import ControlPane from "@/components/ControlPane";
import DocumentsDiff from "@/components/documents/DocumentsDiff";
import DocumentsFieldsDiff from "@/components/documents/DocumentsFieldsDiff";
import DocumentsContentDiff from "@/components/documents/DocumentsContentDiff";
import DocumentsLayoutDiff from "@/components/documents/DocumentsLayoutDiff";
import ExtensionInfo from "@/components/ExtensionInfo";
import * as DiffTypes from "@/DiffTypes";
import {useMemo} from "react";
import {isPdfExportEmbed} from "@/embed/exportMode";

export default function DocumentsPage() {
  const searchParams = useSearchParams();

  const compareAsWorkItems = useMemo(() => !searchParams.get('compareAs') || searchParams.get('compareAs') === 'Workitems', [searchParams]);
  const compareAsFields = useMemo(() => searchParams.get('compareAs') === 'Fields', [searchParams]);
  const compareAsContent = useMemo(() => searchParams.get('compareAs') === 'Content', [searchParams]);
  const compareAsLayout = useMemo(() => searchParams.get('compareAs') === 'Layout', [searchParams]);
  const branchedDocuments = useMemo(() => searchParams.get('branched') === "true", [searchParams]);

  return <>
    <div id="app-header" className="app-header">
      <div className="app-title">
        Diff/merge of Polarion {branchedDocuments ? "Branched " : ""}Documents ({compareAsWorkItems ? "WorkItems" : (compareAsFields ? "Fields" : (compareAsLayout ? "Layout" : "Content"))})
      </div>
      <ExtensionInfo />
    </div>
    {!isPdfExportEmbed() && <ControlPane diff_type={compareAsWorkItems
        ? DiffTypes.DOCUMENTS_DIFF
        : (compareAsFields ? DiffTypes.DOCUMENTS_FIELDS_DIFF : (compareAsLayout ? DiffTypes.DOCUMENTS_LAYOUT_DIFF : DiffTypes.DOCUMENTS_CONTENT_DIFF))}/>}
    {compareAsWorkItems && <DocumentsDiff/>}
    {compareAsFields && <DocumentsFieldsDiff/>}
    {compareAsContent && <DocumentsContentDiff />}
    {compareAsLayout && <DocumentsLayoutDiff />}
  </>;
}
