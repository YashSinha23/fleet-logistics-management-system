import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

// Assignment-only tests use the fixed Grand Central to Empire State stops in verify.ps1.
class RouteFixture {
    public static void main(String[] args) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 18085), 0);
        byte[] body = """
                {"code":"Ok","waypoints":[{"distance":0,"location":[-73.9842,40.7527]},
                {"distance":0,"location":[-73.9857,40.7484]}],
                "routes":[{"distance":1467.9,"duration":183.7,"geometry":{"type":"LineString",
                "coordinates":[[-73.9842,40.7527],[-73.9857,40.7484]]}}]}
                """.getBytes(StandardCharsets.UTF_8);
        server.createContext("/route/v1/driving/", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
    }
}
