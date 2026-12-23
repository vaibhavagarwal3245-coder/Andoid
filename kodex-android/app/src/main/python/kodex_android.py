"""Entry points called from Kotlin (via Chaquopy) for running scripts."""
import ctypes
import os
import threading

import _atharv
import atharv_runner

_run_thread = None


def configure(site_packages_dir):
    os.makedirs(site_packages_dir, exist_ok=True)
    os.environ["ATHARV_SITE_PACKAGES"] = site_packages_dir


def set_bridge(bridge):
    _atharv.set_bridge(bridge)


def run(path, cwd):
    """Runs a script as __main__; returns the exit code."""
    global _run_thread
    _run_thread = threading.get_ident()
    try:
        return int(atharv_runner.run_file(path, cwd))
    finally:
        _run_thread = None


def interrupt():
    """Raises KeyboardInterrupt in the thread that is running a script."""
    thread_id = _run_thread
    if thread_id is None:
        return False
    ctypes.pythonapi.PyThreadState_SetAsyncExc(ctypes.c_ulong(thread_id), ctypes.py_object(KeyboardInterrupt))
    return True
