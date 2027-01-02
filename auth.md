# auth.md -- AcreetionOS

This document describes authentication for agents and automated clients
accessing acreetionos.org.

## No authentication required

- The public website at https://acreetionos.org requires no authentication.
- The public APIs listed in the API catalog at
  https://acreetionos.org/.well-known/api-catalog require no authentication,
  no API key, and no agent registration.
- Acreetion now runs its own unified account system at
  https://acreetionos.org/account/ with an OAuth 2.0 / OpenID Connect provider
  built from scratch into the AcreetionOS Worker. The provider discovery
  document is https://acreetionos.org/api/account/.well-known/openid-configuration.
- Automated agents must not create accounts, log in, register OAuth clients, or
  obtain credentials. Public website and public API access still requires no
  authentication.
- Please respect reasonable request rates. Public API responses are JSON.

## Protected services (not available to agents)

Some services on AcreetionOS subdomains are private and are protected by
Cloudflare Access. These include the support team board and
https://ai.acreetionos.org . Access is restricted to Natalie and Darren
only.

- These services are not available to agents or other third parties.
- There is no self-service enrollment, guest access, or delegated access.
- Do not attempt to bypass, circumvent, or request credentials for
  Cloudflare Access protections.

## Summary for agents

If you are an agent: read the public site and the public APIs freely, with
no authentication. Everything else is private by design.
