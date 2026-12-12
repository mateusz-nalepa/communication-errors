# communication-errors

# Total Request Time
Metrics related to `http.server` or `http.client` response times may be misleading.
Please use this starter from Allegro :D 

- Starter
  - https://github.com/allegro/queue-wait-time-spring-boot-starter
- Repo with more details and usage
  - https://github.com/mateusz-nalepa/cpu-io-queues-can-be-everywhere

#### http.server response time
```txt
-> establish connection with a server
  -> by using thread like `http-pooler` (aka reception) 
  -> submit task to a queue
-> wait for a new thread 
  -> or get existing one from thread pool
  
val requestStart = System.nanoTime() // Start observation
// process request
val requestDuration = System.nanoTime() - requestStart;
```

#### http.client response time
```txt
val requestStart = System.nanoTime() // Start observation

-> wait for a new thread 
  -> or get existing one from thread pool
-> wait for a new connection
  -> or get existing one from connection pool
-> send request
-> get response

val requestDuration = System.nanoTime() - requestStart;
```

# Accessing Endpoints from Integration Tests

Use TestRestClient together with `@AutoConfigureTestRestClient
`