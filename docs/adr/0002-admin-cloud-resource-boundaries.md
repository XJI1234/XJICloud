# Keep cloud service credentials and OSS configuration on separate admin boundaries

Status: accepted (2026-11-30)

The admin console previously mixed ECI and OSS access keys in one credential list and placed task OSS settings inside the combined cloud-resource configuration. That made shared OSS credentials ambiguous and treated AutoDL as an extension of ECI. We decided that OSS is a top-level shared storage configuration while OSS, ECI, and AutoDL each own an independent credential list and API boundary, sharing only visual components. The 8080 platform OSS configuration is authoritative and hot-syncs to 8081; one Bucket, Region, and OSS credential are shared across separate public, ECI-internal, and AutoDL endpoints. AutoDL also gets an editable runtime API address, an independent token list with one current token, and read-only, source-aware Task Defaults.

This supersedes the earlier AutoDL single-token decision: multiple Tokens may be retained, but only one is current and training jobs do not snapshot a Token. OSS connectivity checks cover only the public path because container-internal ECI and AutoDL network paths cannot be truthfully tested from the admin console. Container path evidence must come from actual training or a provider-specific smoke test, not from the OSS settings page.

## Considered Options

- A polymorphic credential model shared by all providers was rejected because OSS and ECI use AccessKey pairs while AutoDL uses a Token, and the three operations need independent boundaries.
- A single OSS endpoint was rejected because browser uploads, ECI internal access, and AutoDL access have different network requirements.
- Multiple OSS connectivity buttons were rejected because the ECI and AutoDL container paths cannot be proven by the admin process.

## Consequences

- Existing `/cloud-access-keys` APIs remain temporarily for compatibility, but new admin pages use provider-specific boundaries.
- Existing platform OSS credentials will be imported as an OSS Access Credential; the old SystemConfig values remain until the new path is verified.
- Credential rotation is add-and-select rather than replacing a stored secret in place; the current credential cannot be deleted.
