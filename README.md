# Smart Campus Sensor & Room Management API

## API Overview

A JAX-RS REST API built with Jersey and Grizzly for managing rooms and sensors across a university campus. All data is stored in memory using ConcurrentHashMap. No database is used.

Base URL: http://localhost:8080/api/v1/

## What I Have Done

- Started the project from scratch using Maven, pulling in Jersey 3 as the JAX-RS implementation and Grizzly as the lightweight embedded HTTP server, so no external application server is needed

- Registered all resources and filters through a ResourceConfig in the App class, with @ApplicationPath setting /api/v1 as the root of every endpoint in the system.

- Wrote a root endpoint that responds to GET /api/v1/ with a JSON object describing the API, who to contact, and where the main resource collections live.

- Gave rooms full lifecycle management — callers can list all rooms, fetch one by its ID, register a new one, or decommission one, though the last operation refuses to proceed if any sensors are still physically assigned to that room.

- Made the sensor collection queryable by type, so a caller asking for CO2 sensors gets back only those, while omitting the parameter returns everything, all through a single endpoint.

- Enforced referential integrity on sensor creation by rejecting any request whose roomId points to a room that does not exist in the system, returning a meaningful error rather than silently accepting bad data.

- Structured sensor readings as a sub-resource so that the history and submission of readings for a specific sensor live under that sensor's own URL, handled entirely by a dedicated class, rather than
  crowding the parent resource.

- Wired up a side effect so that posting a new reading automatically refreshes the currentValue on the parent sensor, keeping the two in sync without requiring a separate update call.

- Wrote three domain-specific exceptions covering room deletion conflicts, missing room references, and sensors in maintenance mode, each producing a precisely coded HTTP response with a clear JSON error body.

- Added a global fallback mapper that catches anything not handled by the specific mappers, ensuring a raw Java exception can never surface to an external caller under any circumstance.

- Attached a single filter class that sits in front of every request and response, writing the HTTP method, URI, and final status code to the server log without touching any resource method.

- Kept all runtime data in a single shared DataStore built on ConcurrentHashMap, giving every resource class access to the same consistent state while remaining safe under concurrent load.

## How to Build and Run

git clone https://github.com/YOUR_USERNAME/smart-campus-api.git
cd smart-campus-api
mvn clean package
mvn exec:java

Server starts at: http://localhost:8080/api/v1/

## Sample curl Commands

# Discovery
curl http://localhost:8080/api/v1/

# Create a room
curl -X POST http://localhost:8080/api/v1/rooms \
  -H "Content-Type: application/json" \
  -d '{"id":"LIB-301","name":"Library Quiet Study","capacity":50}'

# Create a sensor
curl -X POST http://localhost:8080/api/v1/sensors \
  -H "Content-Type: application/json" \
  -d '{"id":"TEMP-001","type":"Temperature","status":"ACTIVE",
       "currentValue":22.5,"roomId":"LIB-301"}'

# Post a reading
curl -X POST http://localhost:8080/api/v1/sensors/TEMP-001/readings \
  -H "Content-Type: application/json" \
  -d '{"value":24.1}'

# Filter sensors by type
curl "http://localhost:8080/api/v1/sensors?type=Temperature"

---

## Conceptual Report

### Part 1.1 — JAX-RS Resource Lifecycle

JAX-RS follows a per-request model by default, meaning a brand new instance of the resource class is constructed each time a request arrives, then discarded once the response is sent. The consequence of this is that instance-level fields inside a resource class cannot be used to persist data — they simply do not survive between requests.

This shaped the architecture of this project significantly. Rather than storing rooms or sensors inside the resource classes, a dedicated DataStore singleton was introduced. Its data lives in static ConcurrentHashMap fields, which means the same map is shared across every request regardless of how many resource instances are created.
ConcurrentHashMap was chosen specifically over regular HashMap because the server handles multiple concurrent requests, and two threads writing to the same map simultaneously would produce unpredictable results without thread-safe data structures.

### Part 1.2 — HATEOAS

HATEOAS is the principle that an API response should not just return data, it should also tell the client where to go next by embedding navigational links. A fully HATEOAS-compliant API functions like a
website — the client starts at one entry point and discovers everything else by following links returned in responses, rather than consulting external documentation.

For developers consuming an API, this is a significant advantage. If a client retrieves a room and the response includes the URL to its sensors, the client never needs to construct that URL manually. This
decouples clients from the server's internal URL structure, meaning the server can reorganise its paths without breaking existing clients as long as the links in the responses remain accurate.

### Part 2.1 — Returning IDs vs Full Objects

Returning only IDs in a list endpoint produces smaller payloads, which consumes less bandwidth. The tradeoff is that a client needing any detail beyond the ID must follow up with individual GET requests for
each item. Across a large collection, this multiplies network calls dramatically, which often hurts performance more than the larger initial payload would have.

Returning full objects costs more data on the first request but eliminates the need for those secondary calls entirely. For a campus management system where operators typically need to scan room names,
capacities, and sensor counts at a glance, sending complete objects in the list is the more practical choice.

### Part 2.2 — Is DELETE Idempotent?

DELETE is idempotent in this implementation. Idempotency means the server reaches the same end state regardless of how many times an identical request is made. The first DELETE on a room removes it and returns 204 No Content. Every subsequent identical request finds no room to delete and returns 404 Not Found. The response code changes, but the server state does not — the room remains absent in both cases. This means clients can safely retry a DELETE without risk of unintended side effects.

### Part 3.1 — Wrong Content-Type Consequences

The @Consumes(MediaType.APPLICATION_JSON) annotation declares a contract: this endpoint will only process requests carrying JSON. When a client sends text/plain or application/xml instead, JAX-RS evaluates the Content-Type header before the request reaches any application code and immediately responds with 415 Unsupported Media Type. The resource method is never called. Without this annotation, the JSON deserialiser would still fail on non-JSON input, but the resulting error would be an uncontrolled 500, which is far less informative and harder to debug from the client's perspective.

### Part 3.2 — @QueryParam vs Path-Based Filtering

Embedding a filter value inside the URL path treats it as a distinct resource, which is semantically misleading. /sensors/type/CO2 implies CO2 is a sub-resource of type, rather than a filter applied to the
sensors collection. Query parameters, by contrast, are universally understood in REST to represent optional constraints on a collection./sensors?type=CO2 reads naturally as "the sensors collection, narrowed to CO2 type."

The practical benefits are also clear. Without the parameter, the endpoint still returns all sensors, so no second route is needed for the unfiltered case. Adding further filters later requires only
appending additional parameters such as ?type=CO2&status=ACTIVE, with no changes to the URL structure.

### Part 4.1 — Sub-Resource Locator Pattern

Rather than registering every possible path in a single resource class, the sub-resource locator pattern hands off responsibility for a nested path segment to a separate dedicated class. In this project,
SensorResource handles /sensors but delegates any path continuing to/readings to SensorReadingResource via a locator method.

The architectural benefit is that each class remains focused on one level of the resource hierarchy. A single monolithic resource class covering every endpoint in the API would become extremely difficult to
maintain as the number of routes grows. Separate classes can also be tested in isolation, and new developers can understand the codebase by reading one class at a time rather than navigating one enormous file.

### Part 5.2 — Why 422 Rather Than 404

A 404 response communicates that the requested URL could not be found on the server. When a client POSTs a sensor with a non-existent roomId, the URL /api/v1/sensors is perfectly valid and was found. The problem lies entirely within the submitted data — a reference inside the JSON body points to a resource that does not exist. HTTP 422 Unprocessable Entity is the correct status for this situation because it signals that the request was syntactically valid and understood, but failed semantic validation. This distinction helps client developers immediately identify that they need to correct their request body
rather than their URL.

### Part 5.4 — Cybersecurity Risk of Stack Traces

A raw Java stack trace handed to an external client is an information disclosure vulnerability. It reveals fully qualified class and package names, which tells an attacker exactly which frameworks and libraries
the application uses. Combined with publicly known CVE databases, this information can be used to identify exploitable vulnerabilities in specific library versions. Line numbers expose the internal source
structure, making targeted injection attempts more precise. Exception messages themselves sometimes contain fragments of SQL queries, file paths, or configuration values that were never intended to leave the server. For all these reasons, this API catches all unhandled throwables through GlobalExceptionMapper and returns only a generic 500 message externally, while writing the full trace to server-side logs for developer use.

### Part 5.5 — Filters for Cross-Cutting Concerns

Placing logging statements inside individual resource methods scatters the same concern across every class in the codebase. Each new endpoint requires the developer to remember to add the logger calls, and any change to the log format demands editing every class that contains them. A JAX-RS filter solves this by intercepting every request and response at the framework level before they reach application code. Logging is configured once and applies universally, including to endpoints added in the future. This keeps resource methods clean and focused purely on business logic, which is the principle that cross-cutting concerns like logging, authentication, and metrics belong in infrastructure layers rather than scattered through domain code.
