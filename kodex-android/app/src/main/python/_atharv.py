"""Console bridge for atharv_runner on Android.

On iOS this module is built into the app in C. On Android it is a thin shim over a Kotlin object
(`ConsoleBridge`) that Chaquopy passes in via set_bridge(). atharv_runner only needs write() and read().
"""
_bridge = None


def set_bridge(bridge):
    global _bridge
    _bridge = bridge


def write(stream, text):
    _bridge.write(int(stream), text)


def read(count=4096):
    """Blocks until the user typed something. Returns bytes; b'' means end of input."""
    text = _bridge.read(int(count))
    return text.encode("utf-8", "replace") if text else b""
