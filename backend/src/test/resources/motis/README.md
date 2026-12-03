# MOTIS test fixtures

These are curated, reduced JSON fixtures matching the official MOTIS v2.11.4 OpenAPI schema:
https://github.com/motis-project/motis/blob/v2.11.4/openapi.yaml

They are not recordings from the team's server. The server was unreachable from the development computer.
The plan uses the existing A02 test times (19 November 2026) and synthetic public trip ids. Geocoding includes
a stop and an address to verify that the backend returns stops only. No account data or credentials are present.

Before production acceptance, compare these fields with recorded `/api/v1/geocode`, `/api/v6/stop` and
`/api/v6/plan` responses from the deployed server and check the same real route as before the source switch.
