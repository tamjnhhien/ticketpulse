# ADR-002: CI/CD pipeline and DevSecOps controls

- **Status:** Accepted
- **Date:** 2026-12-18

## Context

TicketPulse is a monorepo with three deployable services in three languages (Java, Go,
TypeScript). Level 2 has three goals:

- every change is tested and security-checked before merge;
- every image that might ship was scanned first;
- each published artifact is fixed and identifiable, so a GitOps tool (ArgoCD, Level 3) can
  deploy and roll back by changing one value.

Developers work on WSL behind a TLS-inspecting corporate proxy. The same checks must also run
there, not only on GitHub.

## Decision

### 1. One workflow for the whole monorepo, parallel jobs per concern

`.github/workflows/ci.yml` runs on PRs to `main`, pushes to `main`, and `v*` tags.

```
secret-scan ──┐
test-order-service ──┤
test-ticket-worker ──┼──► build-and-scan (matrix: order-service, ticket-worker, web-ui) ──► push to GHCR
test-web-ui ──┘                                                  (main / v* only)
iac-config-scan (independent)
```

- Test jobs use each language's native tooling and dependency cache (Maven, Go modules, npm).
  They run in parallel, so a failure in one service shows up without waiting for the others.
- `build-and-scan` needs **all** test jobs and the secret scan. An image is only built from a
  commit that passed every gate, including commits that change only one service. We accept
  rebuilding unchanged services for now. Path filters can come later if CI time becomes a
  problem.
- Images are built with `docker/build-push-action` using the GitHub Actions layer cache
  (`type=gha`, one scope per service).

### 2. Shift-left security: fail fast, as early as possible

| Control | Tool | Where | Gate |
|---|---|---|---|
| Secrets in code/history | Gitleaks (full history) | CI `secret-scan`, `make secret-scan` | Any finding fails |
| Image vulnerabilities | Trivy `image` | CI `build-and-scan`, `make security-scan` | **Fixable CRITICAL** fails; HIGH+CRITICAL reported as SARIF to GitHub code scanning |
| Dockerfile / IaC misconfig | Trivy `config` | CI `iac-config-scan`, `make security-scan` | HIGH/CRITICAL fails |
| Supply chain of CI itself | Actions pinned to commit SHA, Trivy pinned to a version | `ci.yml`, `Makefile` | Upgrades must be deliberate |

- **Fixable only (`ignore-unfixed`).** The gate fails only on CVEs that have a fix, so it blocks
  on things we can act on. Unfixed CVEs still show in the SARIF report.
- **Accepted risks have an expiry.** Exceptions live in `.trivyignore`, each with a reason and an
  `exp:` date. After that date the gate fails again, so an exception cannot be forgotten. The
  first entries are two Spring Framework 6.2 CVEs. They have no fix on the Boot 3.5 line, and
  the affected features (`XsltView`, SSE view fragments) are not used. The way out is a Spring
  Boot 4 migration.
- **Scan what ships.** The image is built once, loaded locally, scanned, and that same image is
  tagged and pushed. It is not rebuilt after the scan.
- **Same checks locally.** `make test` and `make security-scan` run the same tool versions in
  containers. `scripts/ci-env.sh` trusts `EXTRA_CA_CERT` and maps `HTTPS_PROXY` for Maven, so the
  checks also work behind the corporate proxy. The CA is never baked into a published image.
- **Least privilege.** Workflow permissions are `contents: read`, `packages: write` (GHCR) and
  `security-events: write` (SARIF). Pull requests never push images. SARIF upload is skipped for
  fork PRs, which only get a read-only token.

### 3. Immutable image tags, ready for GitOps

Images go to `ghcr.io/<owner>/ticketpulse-<service>` with:

| Tag | When | Mutable? | Purpose |
|---|---|---|---|
| `sha-<7-char commit>` | every push to `main` and every `v*` tag | **No** | What deployments reference |
| `vX.Y.Z` | release tags | No, by convention | Human-readable releases |
| `latest` | pushes to `main` | Yes | Convenience for local pulls only |

GitOps manifests (Level 3) will pin `sha-…` tags, or better, image digests. Never `latest`.
This gives:
- every running pod maps to an exact commit;
- a rollback is a Git revert of one line in the manifest repo;
- a redeploy can never pick up different bits under the same tag.

## Consequences

- **Gate breadth.** A CVE published overnight can turn `main` red with no code change. This is
  intended: the fix is a dependency bump, or a documented, time-boxed `.trivyignore` entry.
- **Version overrides.** `order-service` overrides some Boot-managed versions (Tomcat, Netty,
  Jackson, PostgreSQL driver, amqp-client) to pick up CVE fixes. Remove the overrides when moving
  to a Boot release that already includes them.
- **Base-image HIGHs.** HIGH CVEs in Alpine base packages (busybox, openssl) are reported but do
  not block. They clear when the upstream base images are rebuilt. Running `apk upgrade` in our
  images would need the proxy CA at build time in the runtime stage, and we chose not to risk
  shipping it.
- **Gitleaks licence.** `gitleaks-action` needs a `GITLEAKS_LICENSE` secret if the repository
  belongs to a GitHub organization. Personal repositories do not.
