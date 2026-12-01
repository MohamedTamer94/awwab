// Markdown links like [text](/setup/) are root-relative; on a GitHub project page they need the base ("/awwab").
export function rehypeBaseLinks({ base }) {
  const walk = (node) => {
    if (node.type === 'element' && node.tagName === 'a' && typeof node.properties?.href === 'string') {
      const h = node.properties.href;
      if (base && h.startsWith('/') && !h.startsWith('//') && !h.startsWith(base + '/') && h !== base) {
        node.properties.href = base + h;
      }
    }
    node.children?.forEach(walk);
  };
  return (tree) => walk(tree);
}
