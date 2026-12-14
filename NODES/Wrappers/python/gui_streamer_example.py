#!/usr/bin/env python3
"""
Tkinter desktop GUI for the Forge Node Python [STREAM] node wrapper (STREAM.py).

Provides a simple graphical interface equivalent to running stream_example.py
from the command line:
  - Connection settings (URL, topic, user, password, CA cert, TLS verify, poll interval)
  - Once mode (control variable + target file picker)
  - Continuous mode (control variable + FPS)
  - Live status indicator, Start/Stop controls, CLI command copy helper, and live logs
"""

from __future__ import annotations

import argparse
import queue
import shlex
import socket
import sys
import time
from pathlib import Path

try:
    import tkinter as tk
    from tkinter import filedialog, messagebox, scrolledtext, ttk
except ImportError as exc:
    print(
        f"Tkinter is not installed for {sys.executable} ({exc}).\n"
        "Install it with:\n"
        "  Fedora/RHEL : sudo dnf install python3-tkinter\n"
        "  Ubuntu/Debian: sudo apt install python3-tk",
        file=sys.stderr,
    )
    sys.exit(1)

from STREAM import STREAM


class StreamerGuiApp:
    """Tkinter GUI controller wrapping Forge Node STREAM client lifecycle."""

    def __init__(self, root: tk.Tk, defaults: argparse.Namespace) -> None:
        self.root = root
        self.root.title("Forge Node — Python Streamer GUI")
        self.root.geometry("760x620")
        self.root.minsize(660, 520)

        self._stream: STREAM | None = None
        self._log_queue: queue.Queue[str] = queue.Queue()
        self._status_queue: queue.Queue[str] = queue.Queue()
        self._running = False

        self.var_url = tk.StringVar(value=defaults.url)
        self.var_topic = tk.StringVar(value=defaults.topic)
        self.var_user = tk.StringVar(value=defaults.user)
        self.var_password = tk.StringVar(value=defaults.password)
        self.var_show_pass = tk.BooleanVar(value=False)

        self.var_ca_cert = tk.StringVar(value=defaults.ca_cert or "")
        self.var_verify_tls = tk.BooleanVar(value=defaults.verify_tls)
        self.var_poll_interval = tk.StringVar(value=str(defaults.poll_interval))

        self.var_once_var = tk.StringVar(value=defaults.once_var or "")
        self.var_target_file = tk.StringVar(value=defaults.image or "")
        self.var_cont_var = tk.StringVar(value=defaults.continuous_var or "")
        self.var_fps = tk.StringVar(value=str(defaults.fps))

        self.var_status = tk.StringVar(value="Stopped")
        self._editable_widgets: list[tk.Widget] = []

        self._build_ui()
        self.root.protocol("WM_DELETE_WINDOW", self._on_close)
        self.root.after(100, self._drain_logs)

    def _build_ui(self) -> None:
        outer = ttk.Frame(self.root, padding=14)
        outer.pack(fill=tk.BOTH, expand=True)

        # Connection section
        conn_frame = ttk.LabelFrame(outer, text="fn-streamer Connection", padding=10)
        conn_frame.pack(fill=tk.X, pady=(0, 10))
        conn_frame.columnconfigure(1, weight=1)
        conn_frame.columnconfigure(3, weight=1)

        ttk.Label(conn_frame, text="Streamer URL:").grid(row=0, column=0, sticky=tk.W, padx=(0, 8), pady=4)
        ent_url = ttk.Entry(conn_frame, textvariable=self.var_url)
        ent_url.grid(row=0, column=1, columnspan=3, sticky=tk.EW, pady=4)

        ttk.Label(conn_frame, text="Node Topic:").grid(row=1, column=0, sticky=tk.W, padx=(0, 8), pady=4)
        ent_topic = ttk.Entry(conn_frame, textvariable=self.var_topic)
        ent_topic.grid(row=1, column=1, sticky=tk.EW, padx=(0, 12), pady=4)

        ttk.Label(conn_frame, text="Poll Interval (s):").grid(row=1, column=2, sticky=tk.W, padx=(0, 8), pady=4)
        ent_poll = ttk.Entry(conn_frame, textvariable=self.var_poll_interval, width=10)
        ent_poll.grid(row=1, column=3, sticky=tk.EW, pady=4)

        ttk.Label(conn_frame, text="Stream User:").grid(row=2, column=0, sticky=tk.W, padx=(0, 8), pady=4)
        ent_user = ttk.Entry(conn_frame, textvariable=self.var_user)
        ent_user.grid(row=2, column=1, sticky=tk.EW, padx=(0, 12), pady=4)

        ttk.Label(conn_frame, text="Password:").grid(row=2, column=2, sticky=tk.W, padx=(0, 8), pady=4)
        pass_box = ttk.Frame(conn_frame)
        pass_box.grid(row=2, column=3, sticky=tk.EW, pady=4)
        pass_box.columnconfigure(0, weight=1)
        self._ent_pass = ttk.Entry(pass_box, textvariable=self.var_password, show="*")
        self._ent_pass.grid(row=0, column=0, sticky=tk.EW)
        chk_show = ttk.Checkbutton(pass_box, text="Show", variable=self.var_show_pass, command=self._toggle_password)
        chk_show.grid(row=0, column=1, padx=(6, 0))

        ttk.Label(conn_frame, text="CA Cert (opt):").grid(row=3, column=0, sticky=tk.W, padx=(0, 8), pady=4)
        ca_box = ttk.Frame(conn_frame)
        ca_box.grid(row=3, column=1, columnspan=2, sticky=tk.EW, padx=(0, 12), pady=4)
        ca_box.columnconfigure(0, weight=1)
        ent_ca = ttk.Entry(ca_box, textvariable=self.var_ca_cert)
        ent_ca.grid(row=0, column=0, sticky=tk.EW)
        btn_ca = ttk.Button(ca_box, text="Browse...", command=self._browse_ca)
        btn_ca.grid(row=0, column=1, padx=(6, 0))

        chk_tls = ttk.Checkbutton(conn_frame, text="Verify TLS certificate", variable=self.var_verify_tls)
        chk_tls.grid(row=3, column=3, sticky=tk.W, pady=4)

        # Modes section
        mode_frame = ttk.LabelFrame(outer, text="Stream Channels", padding=10)
        mode_frame.pack(fill=tk.X, pady=(0, 10))
        mode_frame.columnconfigure(1, weight=1)
        mode_frame.columnconfigure(3, weight=1)

        ttk.Label(mode_frame, text="Once Var (--once-var):").grid(row=0, column=0, sticky=tk.W, padx=(0, 8), pady=4)
        ent_once = ttk.Entry(mode_frame, textvariable=self.var_once_var)
        ent_once.grid(row=0, column=1, sticky=tk.EW, padx=(0, 12), pady=4)

        ttk.Label(mode_frame, text="Target File (--image):").grid(row=0, column=2, sticky=tk.W, padx=(0, 8), pady=4)
        file_box = ttk.Frame(mode_frame)
        file_box.grid(row=0, column=3, sticky=tk.EW, pady=4)
        file_box.columnconfigure(0, weight=1)
        ent_file = ttk.Entry(file_box, textvariable=self.var_target_file)
        ent_file.grid(row=0, column=0, sticky=tk.EW)
        btn_file = ttk.Button(file_box, text="Browse...", command=self._browse_target_file)
        btn_file.grid(row=0, column=1, padx=(6, 0))

        ttk.Label(mode_frame, text="Continuous Var:").grid(row=1, column=0, sticky=tk.W, padx=(0, 8), pady=4)
        ent_cont = ttk.Entry(mode_frame, textvariable=self.var_cont_var)
        ent_cont.grid(row=1, column=1, sticky=tk.EW, padx=(0, 12), pady=4)

        ttk.Label(mode_frame, text="Continuous FPS:").grid(row=1, column=2, sticky=tk.W, padx=(0, 8), pady=4)
        ent_fps = ttk.Entry(mode_frame, textvariable=self.var_fps, width=10)
        ent_fps.grid(row=1, column=3, sticky=tk.EW, pady=4)

        self._editable_widgets.extend([
            ent_url, ent_topic, ent_poll, ent_user, self._ent_pass,
            ent_ca, btn_ca, chk_tls, ent_once, ent_file, btn_file, ent_cont, ent_fps,
        ])

        # Controls bar
        ctrl_bar = ttk.Frame(outer)
        ctrl_bar.pack(fill=tk.X, pady=(0, 10))

        self._btn_start = ttk.Button(ctrl_bar, text="Start Streamer", command=self._start_stream)
        self._btn_start.pack(side=tk.LEFT)

        self._btn_stop = ttk.Button(ctrl_bar, text="Stop", command=self._stop_stream, state=tk.DISABLED)
        self._btn_stop.pack(side=tk.LEFT, padx=(8, 0))

        btn_copy = ttk.Button(ctrl_bar, text="Copy CLI Command", command=self._copy_cli_command)
        btn_copy.pack(side=tk.LEFT, padx=(8, 0))

        btn_clear = ttk.Button(ctrl_bar, text="Clear Logs", command=self._clear_logs)
        btn_clear.pack(side=tk.LEFT, padx=(8, 0))

        self._lbl_status = ttk.Label(ctrl_bar, textvariable=self.var_status, font=("TkDefaultFont", 10, "bold"))
        self._lbl_status.pack(side=tk.RIGHT)

        # Log output
        log_frame = ttk.LabelFrame(outer, text="Live Streamer Log", padding=8)
        log_frame.pack(fill=tk.BOTH, expand=True)

        self._txt_log = scrolledtext.ScrolledText(
            log_frame,
            wrap=tk.WORD,
            state=tk.DISABLED,
            height=12,
            bg="#0d1117",
            fg="#e6edf3",
            insertbackground="#e6edf3",
            font=("TkFixedFont", 10),
        )
        self._txt_log.pack(fill=tk.BOTH, expand=True)

    def _toggle_password(self) -> None:
        self._ent_pass.configure(show="" if self.var_show_pass.get() else "*")

    def _browse_ca(self) -> None:
        chosen = filedialog.askopenfilename(
            title="Select CA / Server Certificate",
            filetypes=[("Certificates", "*.crt *.pem *.cer"), ("All files", "*.*")],
        )
        if chosen:
            self.var_ca_cert.set(chosen)

    def _browse_target_file(self) -> None:
        chosen = filedialog.askopenfilename(
            title="Select Target File to Stream",
            filetypes=[("All files", "*.*"), ("Images", "*.jpg *.jpeg *.png *.gif *.webp")],
        )
        if chosen:
            self.var_target_file.set(chosen)

    def _append_log(self, msg: str) -> None:
        ts = time.strftime("%H:%M:%S")
        self._log_queue.put(f"[{ts}] {msg}")

    def _drain_logs(self) -> None:
        flushed = False
        while True:
            try:
                line = self._log_queue.get_nowait()
            except queue.Empty:
                break
            if not flushed:
                self._txt_log.configure(state=tk.NORMAL)
                flushed = True
            self._txt_log.insert(tk.END, line + "\n")
        if flushed:
            self._txt_log.see(tk.END)
            self._txt_log.configure(state=tk.DISABLED)
        while True:
            try:
                status_text = self._status_queue.get_nowait()
            except queue.Empty:
                break
            if self._running:
                self.var_status.set(status_text)
        if self.root.winfo_exists():
            self.root.after(100, self._drain_logs)

    def _clear_logs(self) -> None:
        self._txt_log.configure(state=tk.NORMAL)
        self._txt_log.delete("1.0", tk.END)
        self._txt_log.configure(state=tk.DISABLED)

    def _set_running_ui(self, running: bool) -> None:
        self._running = running
        state = tk.DISABLED if running else tk.NORMAL
        for w in self._editable_widgets:
            w.configure(state=state)
        self._btn_start.configure(state=tk.DISABLED if running else tk.NORMAL)
        self._btn_stop.configure(state=tk.NORMAL if running else tk.DISABLED)
        self.var_status.set(f"Connecting ({self.var_topic.get().strip()})..." if running else "Stopped")

    def _build_cli_command(self) -> str:
        parts = [
            "python3",
            "./stream_example.py",
            "--url", self.var_url.get().strip(),
            "--topic", self.var_topic.get().strip(),
            "--user", self.var_user.get().strip(),
            "--password", self.var_password.get(),
        ]
        if self.var_ca_cert.get().strip():
            parts.extend(["--ca-cert", self.var_ca_cert.get().strip()])
        if self.var_verify_tls.get():
            parts.append("--verify-tls")
        poll_str = self.var_poll_interval.get().strip()
        if poll_str and poll_str != "0.25":
            parts.extend(["--poll-interval", poll_str])
        if self.var_once_var.get().strip():
            parts.extend(["--once-var", self.var_once_var.get().strip()])
        if self.var_target_file.get().strip():
            parts.extend(["--image", self.var_target_file.get().strip()])
        if self.var_cont_var.get().strip():
            parts.extend(["--continuous-var", self.var_cont_var.get().strip()])
            parts.extend(["--fps", self.var_fps.get().strip() or "2.0"])
        return shlex.join(parts)

    def _copy_cli_command(self) -> None:
        cmd = self._build_cli_command()
        self.root.clipboard_clear()
        self.root.clipboard_append(cmd)
        self._append_log(f"Copied CLI command: {cmd}")

    def _start_stream(self) -> None:
        if self._running:
            return
        url = self.var_url.get().strip()
        topic = self.var_topic.get().strip()
        user = self.var_user.get().strip()
        password = self.var_password.get()
        once_var = self.var_once_var.get().strip()
        cont_var = self.var_cont_var.get().strip()
        target_file = self.var_target_file.get().strip()
        ca_cert = self.var_ca_cert.get().strip() or None

        if not url or not topic or not user or not password:
            messagebox.showerror("Missing Fields", "Streamer URL, Node Topic, Stream User, and Password are required.")
            return
        if not once_var and not cont_var:
            messagebox.showerror("Missing Channel", "Enter at least one control variable (Once Var or Continuous Var).")
            return
        if once_var and not target_file:
            messagebox.showerror("Missing Target File", "Select a target file for Once mode.")
            return
        if target_file and not Path(target_file).is_file():
            messagebox.showerror("File Not Found", f"Target file does not exist:\n{target_file}")
            return
        if ca_cert and not Path(ca_cert).is_file():
            messagebox.showerror("CA File Not Found", f"CA certificate does not exist:\n{ca_cert}")
            return

        try:
            poll_interval = float(self.var_poll_interval.get().strip() or "0.25")
            fps = float(self.var_fps.get().strip() or "2.0")
        except ValueError:
            messagebox.showerror("Invalid Number", "Poll Interval and FPS must be valid numbers.")
            return

        try:
            stream = STREAM(
                streamer_url=url,
                topic=topic,
                user=user,
                password=password,
                ca_cert=ca_cert,
                tls_insecure=not self.var_verify_tls.get(),
                poll_interval=poll_interval,
                on_log=lambda msg: self._append_log(f"[STREAM:{topic}] {msg}"),
                on_status=lambda ok, detail: self._status_queue.put(detail if len(detail) <= 48 else detail[:45] + "..."),
            )
            if once_var:
                stream.register_once_file(once_var, target_file)
                self._append_log(f"Registered once channel '{once_var}' -> {target_file}")
            if cont_var:
                frame_interval = 1.0 / max(0.1, fps)

                def _continuous_producer(stop_event):
                    seq = 0
                    while not stop_event.is_set():
                        seq += 1
                        if target_file:
                            yield Path(target_file).read_bytes()
                        else:
                            yield f"frame-{seq} ts={time.time():.3f}".encode("utf-8")
                        stop_event.wait(frame_interval)

                stream.register_continuous(cont_var, _continuous_producer)
                self._append_log(f"Registered continuous channel '{cont_var}' (fps={fps})")

            self._stream = stream
            self._set_running_ui(True)
            stream.start(blocking=False)
        except Exception as exc:
            self._append_log(f"Start failed: {exc}")
            messagebox.showerror("Streamer Error", str(exc))
            self._stream = None
            self._set_running_ui(False)

    def _stop_stream(self) -> None:
        if self._stream is not None:
            try:
                self._stream.stop()
            except Exception as exc:
                self._append_log(f"Stop error: {exc}")
            self._stream = None
        self._append_log("Streamer stopped.")
        self._set_running_ui(False)

    def _on_close(self) -> None:
        if self._stream is not None:
            try:
                self._stream.stop()
            except Exception:
                pass
            self._stream = None
        self.root.destroy()


def detect_default_streamer_url() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            ip = s.getsockname()[0]
            if ip and not ip.startswith("127."):
                return f"https://{ip}:10443"
    except OSError:
        pass
    return "https://127.0.0.1:10443"


def parse_defaults() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Tkinter GUI for Forge Node Python [STREAM] wrapper")
    parser.add_argument("--url", default=detect_default_streamer_url(), help="fn-streamer URL")
    parser.add_argument("--topic", default="image", help="[STREAM] node topic")
    parser.add_argument("--user", default="admin", help="Stream node user")
    parser.add_argument("--password", default="", help="Stream node password")
    parser.add_argument("--ca-cert", default=None, help="Optional CA certificate path")
    parser.add_argument("--verify-tls", action="store_true", help="Enable strict TLS verification")
    parser.add_argument("--poll-interval", type=float, default=0.25, help="Poll interval in seconds")
    parser.add_argument("--once-var", default="sc", help="Once-mode control variable")
    parser.add_argument("--image", default="", help="Target file path")
    parser.add_argument("--continuous-var", default="", help="Continuous-mode control variable")
    parser.add_argument("--fps", type=float, default=2.0, help="Continuous demo FPS")
    return parser.parse_args()


def main() -> None:
    defaults = parse_defaults()
    root = tk.Tk()
    StreamerGuiApp(root, defaults)
    root.mainloop()


if __name__ == "__main__":
    main()
