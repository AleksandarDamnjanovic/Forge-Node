#!/usr/bin/env python3
'''
Runnable example / CLI for the Forge Node Python [STREAM] node wrapper.

Example (once mode with a target JPEG image):
  python3 stream_example.py \
    --url https://127.0.0.1:10443 \
    --topic first_stream \
    --user cam_user \
    --password my_secret \
    --once-var firstStreamControl \
    --image ./sample.jpg

Example (once + continuous mode together):
  python3 stream_example.py \
    --url https://127.0.0.1:10443 \
    --topic first_stream \
    --user cam_user \
    --password my_secret \
    --once-var firstStreamControl \
    --image ./sample.jpg \
    --continuous-var secondStreamControl \
    --fps 2
'''

import argparse
import time
from pathlib import Path

from STREAM import STREAM


def main():
    parser = argparse.ArgumentParser(description="Forge Node Python [STREAM] node wrapper demo")
    parser.add_argument("--url", required=True, help="fn-streamer base URL (e.g. https://127.0.0.1:10443)")
    parser.add_argument("--topic", required=True, help="[STREAM] node topic from .fn script")
    parser.add_argument("--user", required=True, help="Stream node user from <meta> user=\"...\"")
    parser.add_argument("--password", required=True, help="Raw password matching SHA-256 hash in <meta>")
    parser.add_argument("--ca-cert", default=None, help="Optional CA/streamer certificate path for TLS verification")
    parser.add_argument("--verify-tls", action="store_true", help="Enable strict TLS certificate verification")
    parser.add_argument("--poll-interval", type=float, default=0.25, help="Channel status poll interval in seconds")
    parser.add_argument("--once-var", default=None, help="Control variable name for 'once' mode (e.g. snapOnce)")
    parser.add_argument("--image", default=None, help="Target JPEG/image file path to send in 'once' mode (and fallback frames for 'continuous')")
    parser.add_argument("--continuous-var", default=None, help="Control variable name for 'continuous' mode (e.g. liveFeed)")
    parser.add_argument("--fps", type=float, default=2.0, help="Frame rate for continuous demo stream")
    args = parser.parse_args()

    if not args.once_var and not args.continuous_var:
        parser.error("Provide at least one of --once-var or --continuous-var")

    if args.once_var and not args.image:
        parser.error("--image is required when --once-var is specified")

    if args.image:
        img_path = Path(args.image)
        if not img_path.is_file():
            parser.error(f"Target image file does not exist: {img_path}")

    stream = STREAM(
        streamer_url=args.url,
        topic=args.topic,
        user=args.user,
        password=args.password,
        ca_cert=args.ca_cert,
        tls_insecure=not args.verify_tls,
        poll_interval=args.poll_interval,
    )

    if args.once_var:
        stream.register_once_file(args.once_var, args.image)

    if args.continuous_var:
        frame_interval = 1.0 / max(0.1, args.fps)

        def continuous_producer(stop_event):
            seq = 0
            while not stop_event.is_set():
                seq += 1
                if args.image:
                    yield Path(args.image).read_bytes()
                else:
                    yield f"frame-{seq} ts={time.time():.3f}".encode("utf-8")
                stop_event.wait(frame_interval)

        stream.register_continuous(args.continuous_var, continuous_producer)

    print("Press Ctrl+C to stop.")
    stream.start(blocking=True)


if __name__ == "__main__":
    main()
