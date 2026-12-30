"""Stream selected host fixtures from one view-test run into a local Python process."""

import os
from pathlib import Path
import select
import subprocess
import tempfile


def render(names):
    """Return {fixture_name: PNG bytes} for local inspection. No image files are created."""
    wanted = set(names)
    frames = {}
    pending = bytearray()
    root = Path(__file__).resolve().parents[2]
    with tempfile.TemporaryDirectory(prefix="tinyasr-views-") as directory:
        pipe = Path(directory) / "frames"
        os.mkfifo(pipe, 0o600)
        # On Linux a read/write handle keeps the FIFO open between individual test cases.
        with pipe.open("r+b", buffering=0) as stream:
            env = dict(os.environ, TINYASR_QA_PIPE=str(pipe))
            with subprocess.Popen(["scripts/test-views.sh"], cwd=root, env=env) as tests:
                while True:
                    done = tests.poll() is not None
                    if not select.select([stream], [], [], 0 if done else 0.2)[0]:
                        if done:
                            break
                        continue
                    pending.extend(stream.read(65536))
                    # DataOutputStream.writeUTF (ASCII test names), writeInt, then the PNG.
                    while len(pending) >= 2:
                        end = 2 + int.from_bytes(pending[:2], "big")
                        if len(pending) < end + 4:
                            break
                        size = int.from_bytes(pending[end:end + 4], "big")
                        limit = end + 4 + size
                        if len(pending) < limit:
                            break
                        name = pending[2:end].decode("ascii")
                        if name in wanted:
                            frames[name] = bytes(pending[end + 4:limit])
                        del pending[:limit]
                if tests.returncode:
                    raise subprocess.CalledProcessError(tests.returncode, tests.args)
    if pending or wanted - frames.keys():
        raise ValueError(f"Incomplete fixture stream. Missing {sorted(wanted - frames.keys())}")
    return frames
