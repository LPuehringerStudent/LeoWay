# MOTIS test fixtures

The files in `recorded/` are responses from LeoWay's production MOTIS v2.11.4 server.
The [recording notes](recorded/README.md) list the requests and the reference journey for 4 December 2026.
The recording covers the first journey page. The fake server returns an empty later page.

The other JSON files are reduced, synthetic fixtures matching the official MOTIS v2.11.4 OpenAPI schema:
https://github.com/motis-project/motis/blob/v2.11.4/openapi.yaml

The synthetic plan uses the existing A02 test times (19 November 2026). Its geocode response includes
a stop and an address to verify that the backend returns stops only.
