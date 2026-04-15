#!/usr/bin/env python3
"""
RTCM3 Stream Merger: combines two RTCM3 TCP sources into one TCP server.
Source 1: Main RTCM stream (str2str output with MSM4 + non-GPS ephemeris)
Source 2: BKG ephemeris (GPS ephemeris RTCM 1019)
Output: TCP server for rovers and NTRIP
"""
import sys, socket, select, time, struct, os

SRC1_PORT = int(os.environ.get("SRC1_PORT", "2103"))  # str2str output
SRC2_HOST = os.environ.get("SRC2_HOST", "127.0.0.1")
SRC2_PORT = int(os.environ.get("SRC2_PORT", "2104"))  # BKG ephemeris
OUT_PORT = int(os.environ.get("OUT_PORT", "2102"))     # merged output

def connect_source(host, port, name):
    while True:
        try:
            s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            s.settimeout(5)
            s.connect((host, port))
            s.setblocking(False)
            print(f"Connected to {name} ({host}:{port})", file=sys.stderr, flush=True)
            return s
        except Exception as e:
            print(f"Waiting for {name} ({host}:{port}): {e}", file=sys.stderr, flush=True)
            time.sleep(2)

def main():
    # Output TCP server
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", OUT_PORT))
    srv.listen(10)
    srv.setblocking(False)
    print(f"Merger TCP server on port {OUT_PORT}", file=sys.stderr, flush=True)

    src1 = connect_source("127.0.0.1", SRC1_PORT, "str2str")
    src2 = connect_source(SRC2_HOST, SRC2_PORT, "BKG-ephem")
    clients = []

    while True:
        read_list = [srv, src1, src2]
        try:
            readable, _, _ = select.select(read_list, [], [], 1.0)
        except (ValueError, OSError):
            # Reconnect dead sources
            if src1.fileno() < 0:
                src1 = connect_source("127.0.0.1", SRC1_PORT, "str2str")
            if src2.fileno() < 0:
                src2 = connect_source(SRC2_HOST, SRC2_PORT, "BKG-ephem")
            continue

        for s in readable:
            if s is srv:
                try:
                    conn, addr = srv.accept()
                    conn.setblocking(False)
                    clients.append(conn)
                    print(f"Client: {addr}", file=sys.stderr, flush=True)
                except Exception:
                    pass
            else:
                try:
                    data = s.recv(8192)
                    if not data:
                        raise ConnectionError("EOF")
                except Exception:
                    name = "str2str" if s is src1 else "BKG-ephem"
                    print(f"{name} disconnected, reconnecting...", file=sys.stderr, flush=True)
                    s.close()
                    if s is src1:
                        src1 = connect_source("127.0.0.1", SRC1_PORT, "str2str")
                    else:
                        src2 = connect_source(SRC2_HOST, SRC2_PORT, "BKG-ephem")
                    continue

                # Forward to all clients
                dead = []
                for c in clients:
                    try:
                        c.sendall(data)
                    except Exception:
                        dead.append(c)
                for c in dead:
                    clients.remove(c)
                    try: c.close()
                    except Exception: pass

if __name__ == "__main__":
    main()
