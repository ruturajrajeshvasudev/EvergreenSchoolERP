# Settings of the backend

## On your own computer

The database password is no longer in `application.properties`, because that file is in
Git. It is in `local.properties`, next to `pom.xml`. Git ignores this file, so everybody
has their own:

```
DB_PASSWORD=your MySQL password
```

Start the backend in the project folder, so that the file is found. If it is not found,
the start stops with `Access denied for user 'root'@'localhost' (using password: NO)`.
An environment variable `DB_PASSWORD` works too and wins over the file.

## All settings

| Environment variable | Needed | Meaning |
|---|---|---|
| `DB_PASSWORD` | yes | Password of the database, or in `local.properties` |
| `JWT_SECRET` | yes | Signs the logins. Base64, at least 32 random bytes: `openssl rand -base64 48` |
| `BOOTSTRAP_SECRET` | yes | For `/api/auth/register`, which works only while there is no main admin |
| `ROOT_PASSWORD` | first start with an empty database | Password of the user `root`. Before, a random one was made and written to the log |
| `DB_URL`, `DB_USERNAME` | no | Another database or database user |
| `DB_POOL_SIZE` | no | Connections to MySQL, 10 by default. Enough for the measured load; more made nothing faster |
| `SHOW_SQL=true` | no | Shows every query. Off by default, because it slows the backend down |
| `DDL_AUTO` | no | `update` by default: Hibernate adds missing tables and columns |
| `FRONTEND_ORIGIN` | live server | Address of the UI |
| `FORWARDED_STRATEGY`, `TRUSTED_PROXIES` | behind a proxy | See rate-limits.md |

## On the live server

1. Create the tables of a new database once with `db/new_installation.sql`.
2. Start with `SPRING_PROFILES_ACTIVE=prod`. Then tables change only through the scripts
   in `db/migrations`, and the login cookie is sent only over HTTPS.
3. Use a MySQL user for the backend that may only use this one database, not `root`.

Dates and times are always Indian time, whatever time zone the server and MySQL have.
