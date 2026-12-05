function decodeBase64Url(str) {
  const padded = str.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((str.length + 3) % 4);
  const bytes = Uint8Array.from(atob(padded), c => c.charCodeAt(0));
  return new TextDecoder().decode(bytes);
}

async function execute(tool, args = {}) {
  if (tool === 'tool_format_json') {
    const parsed = JSON.parse(String(args.input ?? ''));
    return { formatted: args.minify ? JSON.stringify(parsed) : JSON.stringify(parsed, null, 2) };
  }
  if (tool === 'tool_decode_jwt') {
    const parts = String(args.token ?? '').trim().split('.');
    if (parts.length < 2) throw new Error('Invalid JWT: expected header.payload[.signature]');
    const header = JSON.parse(decodeBase64Url(parts[0]));
    const payload = JSON.parse(decodeBase64Url(parts[1]));
    return { header, payload, hasSignature: Boolean(parts[2]) };
  }
  if (tool === 'tool_timestamp') {
    const raw = args.value == null ? '' : String(args.value).trim();
    const date = raw === ''
      ? new Date()
      : /^\d+$/.test(raw)
        ? new Date(raw.length <= 10 ? Number(raw) * 1000 : Number(raw))
        : new Date(raw);
    if (Number.isNaN(date.getTime())) throw new Error('Invalid timestamp or date: ' + raw);
    return {
      iso: date.toISOString(),
      epochSeconds: Math.floor(date.getTime() / 1000),
      epochMillis: date.getTime()
    };
  }
  throw new Error('Unknown tool: ' + tool);
}

chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  if (message?.type !== 'mcp_tool_call') return;
  execute(message.tool, message.args || {}).then(
    result => sendResponse({ content: [{ type: 'text', text: JSON.stringify(result, null, 2) }] }),
    error => sendResponse({ isError: true, content: [{ type: 'text', text: error.message }] })
  );
  return true;
});
