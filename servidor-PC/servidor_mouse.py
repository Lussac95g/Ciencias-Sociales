#!/usr/bin/env python3
"""
Mouse Remoto - Servidor para la PC (modo Wi-Fi)
-----------------------------------------------
Recibe los movimientos y teclas que envía la app "Mouse Remoto" del celular
y los convierte en movimientos reales del mouse y del teclado.

Requisitos:  Python 3.8+  y  pynput   (pip install pynput)
Uso:         python servidor_mouse.py
El celular y la PC deben estar en la misma red Wi-Fi (o la PC conectada al
hotspot del celular).
"""

import os
import random
import socket
import sys
import threading

PORT = 5005
PIN_FILE = os.path.join(os.path.expanduser("~"), ".mouse_remoto_pin")


# --------------------------------------------------------------------- PIN
def load_pin() -> str:
    """El PIN se guarda para que el celular pueda reconectarse solo."""
    try:
        with open(PIN_FILE, encoding="utf-8") as f:
            pin = f.read().strip()
            if len(pin) == 4 and pin.isdigit():
                return pin
    except OSError:
        pass
    pin = f"{random.randint(0, 9999):04d}"
    try:
        with open(PIN_FILE, "w", encoding="utf-8") as f:
            f.write(pin)
    except OSError:
        pass
    return pin


def local_ips():
    ips = []
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("10.255.255.255", 1))  # no envía nada; solo elige la interfaz
        ips.append(s.getsockname()[0])
        s.close()
    except OSError:
        pass
    try:
        for ip in socket.gethostbyname_ex(socket.gethostname())[2]:
            if not ip.startswith("127.") and ip not in ips:
                ips.append(ip)
    except OSError:
        pass
    return ips or ["(sin red)"]


# ---------------------------------------------------------- mouse/teclado
class PynputBackend:
    """Mueve el mouse y escribe usando pynput (Windows, macOS y Linux)."""

    def __init__(self):
        from pynput.keyboard import Controller as KController, Key
        from pynput.mouse import Button, Controller as MController

        self.m = MController()
        self.k = KController()
        self.Key = Key
        self.buttons = {"L": Button.left, "R": Button.right, "M": Button.middle}
        self.named = {
            "LEFT": Key.left, "RIGHT": Key.right, "UP": Key.up, "DOWN": Key.down,
            "ENTER": Key.enter, "ESC": Key.esc, "BACKSPACE": Key.backspace,
            "TAB": Key.tab, "SPACE": Key.space, "PAGEUP": Key.page_up,
            "PAGEDOWN": Key.page_down, "HOME": Key.home, "END": Key.end,
            "DELETE": Key.delete,
        }
        for i in range(1, 13):
            self.named[f"F{i}"] = getattr(Key, f"f{i}")
        self.mods = {"CTRL": Key.ctrl, "SHIFT": Key.shift, "ALT": Key.alt, "WIN": Key.cmd}

    def move(self, dx, dy):
        self.m.move(dx, dy)

    def button(self, b, down):
        btn = self.buttons.get(b, self.buttons["L"])
        (self.m.press if down else self.m.release)(btn)

    def click(self, b):
        self.m.click(self.buttons.get(b, self.buttons["L"]))

    def scroll(self, n):
        self.m.scroll(0, n)

    def type_text(self, text):
        self.k.type(text)

    def key(self, name):
        mods, main = [], None
        for part in name.upper().split("+"):
            if part in self.mods:
                mods.append(self.mods[part])
            elif part in self.named:
                main = self.named[part]
            elif len(part) == 1:
                main = part.lower()
        for m in mods:
            self.k.press(m)
        try:
            if main is not None:
                self.k.press(main)
                self.k.release(main)
        finally:
            for m in reversed(mods):
                self.k.release(m)


# ------------------------------------------------------------- protocolo
class MouseServer:
    def __init__(self, backend, pin, on_status=print):
        self.backend = backend
        self.pin = pin
        self.on_status = on_status
        self.client = None  # IP del celular emparejado
        self.hostname = socket.gethostname()
        self.sock = None

    def handle(self, data: bytes, addr):
        """Procesa un mensaje y devuelve la respuesta (o None)."""
        msg = data.decode("utf-8", "replace")
        ip = addr[0]

        if msg == "MR_DISCOVER":
            return f"MR_HERE|{self.hostname}"

        if msg.startswith("PAIR|"):
            if msg[5:].strip() == self.pin:
                self.client = ip
                self.on_status(f"✅ Celular conectado ({ip})")
                return f"OK|{self.hostname}"
            self.on_status(f"❌ Intento con PIN incorrecto desde {ip}")
            return "BAD"

        if ip != self.client:
            return None  # ignora a quien no se emparejó

        cmd, _, rest = msg.partition("|")
        b = self.backend
        try:
            if cmd == "M":
                dx, dy = rest.split("|")
                b.move(int(dx), int(dy))
            elif cmd == "S":
                b.scroll(int(rest))
            elif cmd == "B":
                btn, state = rest.split("|")
                b.button(btn, state == "1")
            elif cmd == "C":
                b.click(rest)
            elif cmd == "T":
                b.type_text(rest)
            elif cmd == "K":
                b.key(rest)
            elif cmd == "PING":
                return "PONG"
        except Exception as e:  # un mensaje dañado no debe tumbar el servidor
            self.on_status(f"Aviso: {e}")
        return None

    def bind(self, port=PORT):
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        self.sock.bind(("", port))

    def serve_forever(self):
        while True:
            try:
                data, addr = self.sock.recvfrom(4096)
            except OSError:
                break
            reply = self.handle(data, addr)
            if reply:
                try:
                    self.sock.sendto(reply.encode("utf-8"), addr)
                except OSError:
                    pass


# -------------------------------------------------------------- ventana
def run_gui(server, ips):
    import tkinter as tk

    root = tk.Tk()
    root.title("Mouse Remoto - Servidor")
    root.configure(bg="#0E1316")
    root.geometry("440x360")

    def label(text, size, color="#ECEFF1", bold=False):
        w = tk.Label(root, text=text, bg="#0E1316", fg=color,
                     font=("Segoe UI", size, "bold" if bold else "normal"))
        w.pack(pady=4)
        return w

    label("🖱️  Mouse Remoto", 20, bold=True)
    label("En la app: modo Wi‑Fi › Conectar", 11, "#90A4AE")
    label("IP de esta PC:", 11, "#90A4AE")
    label("   ".join(ips), 16, "#4FC3F7", bold=True)
    label("PIN:", 11, "#90A4AE")
    label(server.pin, 40, "#FFB300", bold=True)
    status = label("Esperando al celular…", 12, "#A5D6A7")
    label("Deja esta ventana abierta mientras lo usas.", 10, "#607D8B")

    def set_status(s):
        root.after(0, lambda: status.config(text=s))

    server.on_status = set_status
    root.mainloop()


def fatal(msg):
    """Muestra el error en una ventana (el .exe no tiene consola) o en la consola."""
    try:
        import tkinter as tk
        from tkinter import messagebox
        r = tk.Tk()
        r.withdraw()
        messagebox.showerror("Mouse Remoto", msg)
        r.destroy()
    except Exception:
        print(msg)
        try:
            input("Presiona Enter para salir…")
        except Exception:
            pass
    sys.exit(1)


def main():
    try:
        backend = PynputBackend()
    except Exception as e:
        fatal(f"No se pudo cargar pynput: {e}\nInstálalo con:  python -m pip install pynput")

    pin = load_pin()
    ips = local_ips()
    server = MouseServer(backend, pin)

    try:
        server.bind()
    except OSError as e:
        fatal(f"No se pudo abrir el puerto {PORT}.\n¿El servidor ya está abierto en otra ventana?\n\n{e}")
    t = threading.Thread(target=server.serve_forever, daemon=True)
    t.start()

    print("=" * 46)
    print("  MOUSE REMOTO - servidor activo")
    print("  IP de esta PC :", ", ".join(ips))
    print("  PIN           :", pin)
    print("  Puerto UDP    :", PORT)
    print("=" * 46)

    try:
        run_gui(server, ips)
    except Exception:
        # Sin ventana (por ejemplo, sin tkinter): sigue en la consola.
        server.on_status = print
        print("Esperando al celular… (Ctrl+C para salir)")
        try:
            t.join()
        except KeyboardInterrupt:
            pass


if __name__ == "__main__":
    main()
