"""Renders the README film frame by frame. Usage: python3 tools/film/film.py [seconds,seconds…]  (stills when times are given)."""
import functools, http.server, os, subprocess, sys, threading
from playwright.sync_api import sync_playwright
root = os.path.abspath(os.path.join(os.path.dirname(__file__), '../..')); os.chdir(root)
class Q(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a): pass
srv = http.server.ThreadingHTTPServer(('127.0.0.1', 0), Q); threading.Thread(target=srv.serve_forever, daemon=True).start()
FPS, out = 30, 'docs/media/film.mp4'
with sync_playwright() as p:
    b = p.chromium.launch(); pg = b.new_page(viewport={'width': 1280, 'height': 720}); pg.on('pageerror', lambda e: print('ERR', e))
    pg.goto(f'http://127.0.0.1:{srv.server_port}/tools/film/film.html', wait_until='networkidle'); pg.wait_for_timeout(500)
    if len(sys.argv) > 1:
        last = 0
        for t in map(float, sys.argv[1].split(',')):
            while last < t: pg.evaluate(f'seek({last})'); last += .15
            pg.evaluate(f'seek({t})'); pg.screenshot(path=f'/tmp/still_{t}.jpg', type='jpeg', quality=88)
    else:
        ff = subprocess.Popen(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'image2pipe', '-c:v', 'mjpeg', '-r', str(FPS), '-i', '-', '-c:v', 'libx264', '-crf', '19', '-preset', 'medium', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', out], stdin=subprocess.PIPE)
        for i in range(int(pg.evaluate('DUR') * FPS)): pg.evaluate(f'seek({i / FPS})'); ff.stdin.write(pg.screenshot(type='jpeg', quality=92))
        ff.stdin.close(); ff.wait()
    b.close()
