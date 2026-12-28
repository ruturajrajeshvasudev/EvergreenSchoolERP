# Rate limits

Every API has a limit. The server answers `429 Too Many Requests` when it is reached.

| Limit | Starting value | Counted per |
|---|---|---|
| APIs of a logged-in user | 100 in 1 minute | user |
| Calls without a valid login (csrf, refresh, wrong or expired token) | 300 in 1 minute | IP address |
| Login calls, right or wrong password | 60 in 1 minute | IP address |
| Wrong passwords for one account | 5 in 15 minutes | account + IP address, or a known browser |
| Wrong passwords for one account, all unknown browsers together | 50 in 15 minutes | account |
| Wrong passwords for all accounts together | 100 in 15 minutes | IP address |
| Wrong current password when changing the password | 5 in 15 minutes | user |

The values are in `application.properties` under `app.rate-limit`. Restart after a
change. The time starts at the first call, and refused calls do not make it longer.

## The answer

```
HTTP/1.1 429
Retry-After: 899

{ "status": 429, "title": "Too Many Requests",
  "message": "Too many login attempts. Please try again in 15 minutes." }
```

`message` is always there; the other fields are not always sent. `Retry-After` is in
seconds. The UI should show `message` and not repeat the call before that time. The
login answer is the same whether or not the username exists.

## Many logins at the same moment

Checking a password keeps one processor busy for about a quarter of a second, on purpose.
Only half of the processors do this at the same time (at least one), and the other logins
wait, so that everybody who is logged in already is not slowed down. A login that waited
20 seconds gets 429 with "Many people are logging in right now. Please try again in 5
seconds." It does not count as a wrong password.

## Known browser

A correct login also sets the cookie `known_device` (90 days, signed, HttpOnly). It
gives that browser its own 5 wrong passwords. So somebody else typing wrong passwords
for a username cannot lock the owner out of a browser they have used before. The
cookie is not a login. The UI needs no change if it already sends cookies.

## Behind a proxy (nginx, HAProxy)

By default the `X-Forwarded-For` header is ignored, because a caller can fake it.
Behind a proxy every call then seems to come from the proxy, and all users would share
one limit. So set these when the server goes behind a proxy:

```
FORWARDED_STRATEGY=web-server
TRUSTED_PROXIES=127.0.0.0/8,::1/128      # the address of the proxy; this is the default
```

The proxy must add the caller's address to `X-Forwarded-For` (nginx:
`$proxy_add_x_forwarded_for`; HAProxy: `option forwardfor`), and the backend port must
not be open to the internet.

## Good to know

- The counts are in the memory of the server: no Redis and no extra database call. A
  restart clears them.
- With two or more servers, each one counts for itself, so the real limit is multiplied
  by the number of servers. Then the counts need a shared store such as Redis, or the
  limit moves to the load balancer.
- This stops password guessing and one user or address overloading the server. It does
  not stop an attack from thousands of addresses. That needs a service such as
  Cloudflare in front.
