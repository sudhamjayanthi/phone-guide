const screen = document.getElementById('android');
const status = document.getElementById('status');
const error = document.getElementById('error');
let size = [0, 0];
let pointer = null;
let refreshing = false;

async function input(data) {
  error.textContent = '';
  try {
    const response = await fetch('/api/input', {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(data)});
    const result = await response.json();
    if (!response.ok) throw new Error(result.message);
  } catch (failure) { error.textContent = failure.message; }
}

function point(event) {
  const rect = screen.getBoundingClientRect();
  const borderX = screen.clientLeft;
  const borderY = screen.clientTop;
  return {
    x: Math.max(0, Math.min(size[0] - 1, Math.round((event.clientX - rect.left - borderX) / screen.clientWidth * size[0]))),
    y: Math.max(0, Math.min(size[1] - 1, Math.round((event.clientY - rect.top - borderY) / screen.clientHeight * size[1]))),
  };
}

screen.addEventListener('pointerdown', event => {
  pointer = {...point(event), time: performance.now()};
  screen.setPointerCapture(event.pointerId);
});
screen.addEventListener('pointercancel', () => { pointer = null; });
screen.addEventListener('pointerup', event => {
  if (!pointer) return;
  const end = point(event);
  const start = pointer;
  pointer = null;
  if (Math.hypot(end.x - start.x, end.y - start.y) < 15) input({action: 'tap', x: start.x, y: start.y});
  else input({action: 'swipe', x: start.x, y: start.y, endX: end.x, endY: end.y, duration: Math.round(Math.min(1000, Math.max(100, performance.now() - start.time)))});
});
document.querySelectorAll('[data-key]').forEach(button => button.addEventListener('click', () => input({action: 'key', key: button.dataset.key})));
document.getElementById('text-form').addEventListener('submit', event => {
  event.preventDefault();
  const text = document.getElementById('text').value;
  if (text) input({action: 'text', text});
});

async function refresh() {
  if (refreshing) return;
  refreshing = true;
  try {
    const response = await fetch('/api/status');
    const state = await response.json();
    status.textContent = state.message;
    screen.hidden = !state.connected;
    document.getElementById('waiting').hidden = state.connected;
    if (state.connected) {
      size = [state.width, state.height];
      const image = await fetch(`/frame.png?time=${Date.now()}`);
      if (image.ok) {
        const url = URL.createObjectURL(await image.blob());
        const previous = screen.src;
        screen.onload = () => { if (previous.startsWith('blob:')) URL.revokeObjectURL(previous); };
        screen.src = url;
      }
    }
  } catch { status.textContent = 'Mirror disconnected. Keep the server running, then reload.'; }
  finally { refreshing = false; }
}
refresh();
setInterval(refresh, 700);
