import { useMemo, type ReactNode } from "react";
import { parseMarkdown } from "../../core/library";

/** Bold, italic and code inside a line; everything else stays plain text. */
function inline(text: string): ReactNode[] {
  return text.split(/(\*\*[^*]+\*\*|__[^_]+__|`[^`]+`|\*[^*\s][^*]*\*|(?<![\p{L}\p{N}_])_[^_\s](?:[^_]*[^_\s])?_(?![\p{L}\p{N}_]))/gu).map((part, i) => {
    if (/^(\*\*|__).+(\*\*|__)$/.test(part)) return <strong key={i}>{part.slice(2, -2)}</strong>;
    if (/^`.+`$/.test(part)) return <code key={i}>{part.slice(1, -1)}</code>;
    if (/^(\*.+\*|_[^_].*_)$/.test(part)) return <em key={i}>{part.slice(1, -1)}</em>;
    return part;
  });
}

export function Markdown({ source }: { source: string }) {
  const blocks = useMemo(() => parseMarkdown(source), [source]);
  if (blocks.length === 0) return <p className="muted small">The author has not written a description.</p>;
  return (
    <div className="ml-text">
      {blocks.map((block, i) => {
        switch (block.kind) {
          case "heading":
            return block.level <= 2 ? <h4 key={i}>{inline(block.text)}</h4> : <h5 key={i}>{inline(block.text)}</h5>;
          case "list": {
            const items = block.items.map((item, n) => <li key={n}>{inline(item)}</li>);
            return block.ordered ? <ol key={i}>{items}</ol> : <ul key={i}>{items}</ul>;
          }
          case "quote":
            return <blockquote key={i}>{inline(block.text)}</blockquote>;
          case "code":
            return <pre key={i}>{block.text}</pre>;
          default:
            return <p key={i}>{inline(block.text)}</p>;
        }
      })}
    </div>
  );
}
