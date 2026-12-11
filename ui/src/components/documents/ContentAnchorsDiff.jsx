import PairHeader from "@/components/PairHeader";
import {useEffect, useState} from "react";
import ContentBlocksDiff from "@/components/documents/ContentBlocksDiff";

export const CONTENT_ABOVE = "ABOVE";
export const CONTENT_BELOW = "BELOW";
export const CONTENT_POSITIONS = [CONTENT_ABOVE, CONTENT_BELOW];

// The blocks of a content region which differ: runs of document text and wiki blocks, each merged on its own.
export const contentBlocks = (anchorsPair, contentPosition) =>
    (contentPosition === CONTENT_ABOVE ? anchorsPair.blocksAbove : anchorsPair.blocksBelow) || [];

export const blockSelectionIndex = (pairIndex, contentPosition, block) => `${pairIndex}${contentPosition}_${block.index}`;

export const blockSelection = (anchorsPair, contentPosition, block) => ({
  anchorsPair: anchorsPair,
  contentPosition: contentPosition,
  blockIndex: block.index
});

const blockLabel = (block, contentPosition, anchorId, blocksCount) => {
  const what = block.kind === "WIKI" ? "wiki block" : "document text";
  const where = contentPosition === CONTENT_ABOVE ? "above" : "below";
  const which = blocksCount > 1 ? ` (block ${block.index + 1})` : "";
  return `Select the ${what} ${where} ${anchorId}${which} for merge`;
};

export default function ContentAnchorsDiff({ anchorsPair, currentIndex, mergingContext }) {
  const [asHeaderInDocument] = useState(anchorsPair.leftAnchor ?
      anchorsPair.leftAnchor.outlineNumber && !anchorsPair.leftAnchor.outlineNumber.includes('-') :
      anchorsPair.rightAnchor.outlineNumber && !anchorsPair.rightAnchor.outlineNumber.includes('-'));

  useEffect(() => {
    CONTENT_POSITIONS.forEach(contentPosition => contentBlocks(anchorsPair, contentPosition).forEach(block =>
        mergingContext.setPairSelected(blockSelectionIndex(currentIndex, contentPosition, block), blockSelection(anchorsPair, contentPosition, block), false)));
  }, [anchorsPair]);

  const anchorId = (anchorsPair.leftAnchor || anchorsPair.rightAnchor)?.id;

  const renderBlocks = (contentPosition) => {
    const blocks = contentBlocks(anchorsPair, contentPosition);
    return blocks.map(block => {
      const index = blockSelectionIndex(currentIndex, contentPosition, block);
      const selected = mergingContext.isIndexSelected(index);
      return <ContentBlocksDiff key={index} label={blockLabel(block, contentPosition, anchorId, blocks.length)} kind={block.kind}
                                oldValue={block.leftDiff} newValue={block.rightDiff} selected={selected}
                                selectedCallback={() => mergingContext.setPairSelected(index, blockSelection(anchorsPair, contentPosition, block), !selected)} />;
    });
  };

  return <div className={`wi-diff container-fluid g-0`} data-testid={`${anchorsPair.leftAnchor ? anchorsPair.leftAnchor.id : "NONE"}_${anchorsPair.rightAnchor ? anchorsPair.rightAnchor.id : "NONE"}`}>
    {renderBlocks(CONTENT_ABOVE)}
    <PairHeader leftWorkItem={anchorsPair.leftAnchor} rightWorkItem={anchorsPair.rightAnchor} asHeaderInDocument={asHeaderInDocument}
                style={{backgroundColor: "#f6f6f6", display: 'flex'}} />
    {renderBlocks(CONTENT_BELOW)}
  </div>
}
