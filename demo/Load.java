import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Usage: java Load.java <count> <url> [<url> ...]. Requests are spread round-robin across the URLs. */
public class Load {

    public static void main(String[] args) throws Exception {
        int count = Integer.parseInt(args[0]);
        List<String> urls = Arrays.asList(args).subList(1, args.length);
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

        long begin = System.nanoTime();
        List<CompletableFuture<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(urls.get(i % urls.size())))
                    .timeout(Duration.ofSeconds(60))
                    .GET()
                    .build();
            calls.add(client.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                    .thenApply(HttpResponse::statusCode)
                    .exceptionally(error -> -1));
        }

        Map<Integer, Integer> byStatus = new TreeMap<>();
        for (CompletableFuture<Integer> call : calls) {
            byStatus.merge(call.get(90, TimeUnit.SECONDS), 1, Integer::sum);
        }
        long millis = (System.nanoTime() - begin) / 1_000_000;
        System.out.println("Sent " + count + " requests in " + millis + " ms. Status codes: " + byStatus);
    }
}