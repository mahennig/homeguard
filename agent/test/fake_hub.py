"""HTTPS server for the Windows agent test: stores the first report it receives and stops."""
import json
import ssl
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer

cert, key, out = sys.argv[1:4]


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers["Content-Length"])).decode("utf-8")
        with open(out, "w", encoding="utf-8") as fh:
            json.dump({"path": self.path, "authorization": self.headers.get("Authorization"), "body": json.loads(body)}, fh)
        self.send_response(204)
        self.end_headers()


server = HTTPServer(("127.0.0.1", 8443), Handler)
context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
context.load_cert_chain(cert, key)
server.socket = context.wrap_socket(server.socket, server_side=True)
while True:
    server.handle_request()
