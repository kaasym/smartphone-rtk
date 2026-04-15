#!/usr/bin/env python3
"""
ByNav Binary Proxy: patches GPSEPHEMB (ID 7) -> RAWEPHEM (ID 41)
so that RTKLIB str2str can convert it to RTCM 1019.
Reads from serial, patches, outputs to TCP server.
With USB-disconnect recovery (SRV-006 fix).
"""
import sys, os, socket, struct, time, termios

SERIAL_PORT = os.environ.get("SERIAL_PORT", "/dev/c2m2x")
SERIAL_BAUD = int(os.environ.get("SERIAL_BAUD", "115200"))
TCP_PORT = int(os.environ.get("TCP_PORT", "2110"))

def crc32_novatel(data):
    crc = 0
    for byte in data:
        crc ^= byte
        for _ in range(8):
            if crc & 1:
                crc = (crc >> 1) ^ 0xEDB88320
            else:
                crc >>= 1
    return crc & 0xFFFFFFFF

def set_serial(fd, baud):
    baud_const = termios.B115200
    attrs = termios.tcgetattr(fd)
    attrs[0] = 0
    attrs[1] = 0
    attrs[2] = termios.CS8 | termios.CREAD | termios.CLOCAL
    attrs[3] = 0
    attrs[4] = baud_const
    attrs[5] = baud_const
    attrs[6][termios.VMIN] = 1
    attrs[6][termios.VTIME] = 0
    termios.tcsetattr(fd, termios.TCSANOW, attrs)

def open_serial():
    """Open serial port with retry on failure."""
    while True:
        try:
            fd = os.open(SERIAL_PORT, os.O_RDONLY | os.O_NOCTTY)
            set_serial(fd, SERIAL_BAUD)
            f = os.fdopen(fd, "rb", buffering=0)
            print(f"Serial opened: {SERIAL_PORT} @ {SERIAL_BAUD}", file=sys.stderr, flush=True)
            return f
        except OSError as e:
            print(f"Serial open failed: {e} — retrying in 2s", file=sys.stderr, flush=True)
            time.sleep(2)

def main():
    serial_file = open_serial()

    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("127.0.0.1", TCP_PORT))
    srv.listen(5)
    srv.setblocking(False)
    print(f"TCP server: 127.0.0.1:{TCP_PORT}", file=sys.stderr, flush=True)

    clients = []
    buf = bytearray()

    while True:
        try:
            conn, addr = srv.accept()
            conn.setblocking(False)
            clients.append(conn)
            print(f"Client: {addr}", file=sys.stderr, flush=True)
        except BlockingIOError:
            pass

        try:
            chunk = serial_file.read(4096)
            if not chunk:
                time.sleep(0.01)
                continue
        except OSError as e:
            print(f"Serial read error: {e} — reconnecting", file=sys.stderr, flush=True)
            try: serial_file.close()
            except: pass
            serial_file = open_serial()
            buf.clear()
            continue

        buf.extend(chunk)

        output = bytearray()
        while len(buf) >= 3:
            if buf[0] == 0xAA and buf[1] == 0x44 and buf[2] in (0x12, 0x13):
                if buf[2] == 0x12:
                    hdr_len = 12
                    if len(buf) < 12: break
                    pay_len = buf[3]
                else:
                    hdr_len = 28
                    if len(buf) < 28: break
                    pay_len = buf[8] | (buf[9] << 8)

                total_len = hdr_len + pay_len + 4
                if len(buf) < total_len: break

                msg_id = buf[4] | (buf[5] << 8)

                if msg_id == 7:
                    header = bytearray(buf[:hdr_len])
                    payload = bytes(buf[hdr_len:hdr_len+pay_len])
                    header[4] = 41
                    header[5] = 0
                    full = bytes(header) + payload
                    crc = struct.pack("<I", crc32_novatel(full))
                    output.extend(full + crc)
                else:
                    output.extend(buf[:total_len])

                buf = buf[total_len:]
            else:
                output.append(buf[0])
                buf = buf[1:]

        if output and clients:
            dead = []
            for c in clients:
                try:
                    c.sendall(bytes(output))
                except (BrokenPipeError, ConnectionResetError, BlockingIOError):
                    dead.append(c)
            for c in dead:
                clients.remove(c)
                try: c.close()
                except: pass

if __name__ == "__main__":
    main()
