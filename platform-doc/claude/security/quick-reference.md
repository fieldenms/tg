# Security — Quick Reference

TG uses domain-centric authorization: security tokens are classes whose names encode the entity and operation, applied declaratively to DAO methods and producers via `@Authorise`.

## Security Token Templates

| Template | Token Name Pattern | Label | Purpose |
|---|---|---|---|
| `MAIN_MENU_ITEM_ACCESS` | `MiEntity_MainMenuCanAccess_Token` | Can Access · main menu | Main menu items; generated (see *Main menu item access* below) |
| `MASTER_MENU_ITEM_ACCESS` | `Entity_CanAccess_Token` | Can Access · master menu | Compound master menu items |
| `MASTER_OPEN` | `Entity_CanOpen_Token` | Can Open | Opening entity masters (see *Master-open token enforcement* below) |
| `READ` | `Entity_CanRead_Token` | Can Read | Reading data |
| `READ_MODEL` | `Entity_CanReadModel_Token` | Can Read Model | Reading data model |
| `SAVE` | `Entity_CanSave_Token` | Can Save | Standard save (most common) |
| `SAVE_NEW` / `SAVE_MODIFIED` | `Entity_CanSaveNew_Token` / `Entity_CanSaveModified_Token` | Can Save New / Can Save Modified | Separate create vs update (rare) |
| `DELETE` | `Entity_CanDelete_Token` | Can Delete | Deletion |
| `EXECUTE` | `Entity_CanExecute_Token` | Can Execute | Action execution; language support of DSL text editors (see below) |
| `MODIFY` | `Entity_CanModify_Property_Token` | Can Modify property | Property-level modification |
| `READ_PROP` | `Entity_CanRead_Property_Token` | Can Read property | Property-level reading in centres and with the Web API |

The class name of a token identifies its template (`Template.of(tokenType)`), so the name patterns must not overlap (`TemplateTest` checks this).
A token whose class name matches no pattern, such as a module token or a token for a specific purpose, has no template.

The Security Matrix filters tokens by template, so name tokens by the patterns above: a token with another name is found only under *Special* (see *Security Matrix* below).

Generally only `SAVE` is used. `SAVE_NEW` / `SAVE_MODIFIED` are for the rare cases where create and update need separate permissions.

A `READ_PROP` token is specified with `@Authorise` on the property, and guards its values in centres and with the Web API (`TokenUtils.authorisePropertyReading`).
In centres and on Home, it guards the totals of the column with the property too, so do not refer to a guarded property in a total of another column.
In a centre, it is checked for columns and criteria only, so do not use a guarded property as the tooltip of another column, in a custom fetch provider (`setFetchProvider`), or as an additional property of an autocompleter (`withProps`).
Entity Masters do not check it, so whoever may open a master sees all values in it.
To restrict access to some of the values, move them to a separate entity with a one-to-one relationship, and embed its master as a menu item with its own tokens (see *Values with restricted access* in `reference.md`).

## Standard token set for a new persistent entity

Every new persistent entity needs the canonical CRUD token set, wired in three places: token classes, the application's release SQL, and (where applicable) `@Authorise` annotations.

| Token | Always | Notes |
|---|---|---|
| `Entity_CanSave_Token` | Yes | Save / update |
| `Entity_CanDelete_Token` | If deletable | Skip for activatable entities where deactivation replaces deletion |
| `Entity_CanRead_Token` | Yes | Reading rows |
| `Entity_CanReadModel_Token` | Yes | Reading the data model (centre and GraphQL metadata) |

For action entities, replace this set with `Entity_CanExecute_Token`.
For masters, see *Master-open token enforcement* and *Compound master menu item access* below.

Wire each new token into the release SQL (insert into `SECURITYROLEASSOCIATION_`) so it is granted to the appropriate roles (typically `ADMIN` at minimum).

**PR-review checkpoint — easy to miss:** `CanRead` / `CanReadModel` are *silent* gaps; there is no `@Authorise` annotation whose absence would flag them.
When a PR introduces a new persistent entity, explicitly confirm both tokens exist as classes *and* are granted in the SQL script.

## Master-open token enforcement

There are two parallel enforcement paths depending on which open action fires:

**Simple master** (and action-entity simple master) — opened via `EntityEditAction` / `EntityNewAction` (built by `StandardActions.EDIT_ACTION` / `NEW_ACTION`).
`EntityManipulationActionProducer.provideDefaultValues` calls `TokenUtils.authoriseOpening(entityTypeSimpleName, ...)`, which probes the `ISecurityTokenProvider` for three simple names in order — first hit authorises:

1. `<Entity>Master_CanOpen_Token`
2. `Open<Entity>MasterAction_CanOpen_Token`
3. `<Entity>_CanExecute_Token`

If none resolve, the lookup returns `failure(ERR_TOKEN_NOT_FOUND)` and the producer propagates it via `ifFailure(Result::throwRuntime)` — the master will not open at runtime.

**Compound master** — opened via the application's `Open<Entity>MasterAction` (built by `Compound.openEdit` / `openNew`).
The application's concrete producer (extending `AbstractProducerForOpenEntityMasterAction`) must annotate its `provideDefaultValues` override with `@Authorise(Open<Entity>MasterAction_CanOpen_Token.class)`.
The platform base class does **not** invoke `TokenUtils.authoriseOpening` and does **not** discover the token by convention; missing the annotation leaves the open unguarded.

A compound master is **not** fully secured by the open token alone — each compound-master menu item requires its own access token, see *Compound master menu item access* below.

Which name to declare for a given entity is a Web UI / entity-model decision — see *Master Kinds and Open Tokens* in `web-ui/quick-reference.md`.

The same tokens, together with `IFilter`, decide whether a user receives the keys and descriptions of recently opened records (`RecentRecordsResource`), see *Recent records* in `reference.md`.

## Compound master menu item access

Each compound-master menu item is its own action entity (`<Entity>Master_Open<M>_MenuItem`, extending `AbstractFunctionalEntityForCompoundMenuItem`) with its own DAO.
Activating a menu item triggers the platform to call `save()` on its DAO — that `save()` invocation is the authorisation gate.

The application's menu-item DAO must annotate `save()` with `@Authorise(<Entity>Master_Open<M>_MenuItem_CanAccess_Token.class)` (template `MASTER_MENU_ITEM_ACCESS`):

```java
@EntityType(RosterProfileMaster_OpenMain_MenuItem.class)
public class RosterProfileMaster_OpenMain_MenuItemDao
        extends CommonEntityDao<RosterProfileMaster_OpenMain_MenuItem>
        implements RosterProfileMaster_OpenMain_MenuItemCo {

    @Override
    @Authorise(RosterProfileMaster_OpenMain_MenuItem_CanAccess_Token.class)
    public RosterProfileMaster_OpenMain_MenuItem save(final RosterProfileMaster_OpenMain_MenuItem entity) {
        return super.save(entity);
    }
}
```

Tokens go in `security/tokens/compound_master_menu/`.
Each menu item requires its own token + annotation pair; like the compound-master open path, the platform does not probe by convention, so a missing `@Authorise` silently allows menu-item access.

**Compound-master security checklist:**
- Compound master open: `Open<Entity>MasterAction_CanOpen_Token` + `@Authorise` on `Open<Entity>MasterActionProducer.provideDefaultValues`.
- For each menu item `M`: `<Entity>Master_Open<M>_MenuItem_CanAccess_Token` + `@Authorise` on `<Entity>Master_Open<M>_MenuItemDao.save`.
- Wire all tokens into the application's release SQL so they get associated with the appropriate roles.

## Main menu item access

What a person sees in the main menu is granted per role: every menu item has a security token, and `MenuProducer` serves only the items whose token is granted to at least one active role of the person, on desktop and mobile.
Groups without accessible items are left out; modules without accessible items are read-only tiles in the classic navigation, and are not shown in the new one.

- **The tokens are generated at startup**, in package `${tokens.package}.main_menu` — do not hand-write them.
  A token is named after the type that identifies the item: the `Mi…` type of a centre, the entity type of a master, or the class of a custom view, e.g. `MiWorkOrder_MainMenuCanAccess_Token`, `SecurityMatrixInsertionPoint_MainMenuCanAccess_Token`.
- **Their place in the Security Matrix** is declared with `.securityToken(...)` on the modules and groups of the menu (see *Main Menu* in `web-ui/quick-reference.md`).
- **Running a centre in the main menu** is authorised by its menu-item token alone: if granted, the centre can be run, paged, refreshed and exported without `Entity_CanRead_Token`; if not, it is denied even with that token.
  All other centres (e.g., embedded ones) and the Web API check `CanRead`, so revoking a menu-item token does not affect access to the same data through them.
- **Custom views** check the token when they load.
  A master in the main menu is authorised by its own tokens, and its menu-item token only governs the menu.
- **The Home card of a menu item** is authorised by the same token, and its summaries as running the centre.
  Summaries of columns that the user may not read are left out.
- **Menu settings of a user** (order, favourites etc.) are changed by the user alone, without tokens, and only for accessible entries.
- **A new menu item is accessible to no role until its token is granted**: wire its token into the release SQL, as for any new token.

See *Main Menu Item Access* in `reference.md`.

## Security Matrix

Tokens are granted to roles in the Security Matrix, which shows the tokens as a tree and the roles as columns.

- **Toggles filter tokens by template**: *All*, one per template that the application has tokens of, and *Special* for tokens for a specific purpose, whose class names match no template.
  Module tokens are shown only if there are tokens of the selected templates under them.
  Several can be selected together.
- **The token and role filters** match titles: commas separate alternatives, `*` or `%` stands for any characters, and an alternative with either matches the whole title, e.g. `*Can Access`, `Main Menu: Work Orders*`.
- **Check boxes affect and reflect only what is shown.**
  While tokens are filtered, the number next to a module token tells how many tokens ticking it affects.
  E.g., to grant a role all menu items of a module and nothing else, select *Can Access · main menu* and tick the module token for that role.

See *Security Matrix* in `reference.md`.

## Language Support of DSL Text Editors

- Each implementation of `IDslSupport` that is used with `asDslText` needs a token named after its class, `<SupportClass>_CanExecute_Token`, such as `FormulaSupport_CanExecute_Token` for `FormulaSupport`.
- The platform looks the token up by this name for every request of the editor; if it does not exist, nobody is authorised, which is logged as an error.
- It is the only token that is checked, so grant it to all roles that can open the masters with such editors, incl. those that only view the text, as the colours depend on it too.
- Users without the token get an editor of plain text; `DslTextValidator` applies to their changes regardless.

See *Language support of DSL text editors* in `reference.md`.

## Applying a Token

```java
@Override @SessionRequired @Authorise(Project_CanDelete_Token.class)
public int batchDelete(final Collection<Long> entitiesIds) { ... }
```

Apply to DAO methods and producers.
Combine with `@SessionRequired` for transactional methods.

## CSRF Protection

Web UI requests are authenticated by the `authenticator` cookie, which is `Secure`, `HttpOnly` and `SameSite=Lax` (`AbstractWebResourceGuard.mkAuthenticationCookie`).
`platform-web-resources/web.filters.CsrfProtectionFilter` detects CSRF and rejects such requests.
Web API resources authenticated by headers (e.g. API keys) and attached to the `Component` default host are not affected.

Resources that an application attaches elsewhere — e.g. to the `Component` default host, as with the login, logout and password reset resources — are outside this filter.
The factories of the login and password reset resources (`LoginResourceFactory`, `LoginInitiateResetResourceFactory`, `LoginCompleteResetResourceFactory`) apply the same check with `CsrfProtectionFilter.rejectIfForged`.
`LogoutResourceFactory` does not apply the check: `LogoutResource` handles `GET` only, as identity providers call it cross-site for front-channel logout.

See *CSRF Protection* in `reference.md` for the cookie attributes, reverse proxy requirements and wiring.

## Password Hashing

Passwords are hashed with Argon2id by `PasswordHasher`.
Hash with `UserSecretCo.hashPasswd(passwd, salt)`, and verify with `UserSecretCo.verifyPasswd(passwd, secret)`, not by comparing hashes, as each is verified with the parameters that it was computed with.
Both throw `PasswordHasherBusyException` if too many passwords are being hashed, which is not a failed login attempt, and does not affect further ones.
A reverse proxy should limit the rate of `POST` requests to paths that start with `/login` and `/forgotten` by address.

See *Password Hashing* in `reference.md` for the parameters, limits, hashes of earlier versions, and an example for HAProxy.

## Login Lockout and Password Reset Cooldown

`LoginAttemptTracker` briefly blocks a username after repeated failed login attempts.
An account that can sign in with a password is locked out (deactivated, its secret removed) after `LOCKOUT_THRESHOLD` (6) failed attempts within 24 hours; `AccountLockout` performs the lockout asynchronously.
`PasswordResetCooldown` limits password reset to once per user within 5 minutes, and each reset replaces the link sent before.
`PasswordResetInitiator` assigns and emails reset links asynchronously; a failure is logged, not reported to the requester, and ends the cooldown.
Only the hash of a reset UUID is stored; the UUID to send is available from `PasswordResetUuid` when it is assigned.
Responses do not disclose whether a username identifies an account.
The state is held in memory per application server, and time is measured with a Guava `Ticker`, which tests replace with a manual one (see `testing/quick-reference.md`).

See *Login Lockout and Password Reset Cooldown* in `reference.md` for the exact attempt counting, lockout and reset link rules.

## Values That Stay on the Server

**`@Invisible` properties** — the value of a property annotated with `@Invisible` is not available to clients:
- it is never serialised (`EntitySerialiser.createCachedProperties`), whether or not the property is fetched, and clients do not know of the property (it is absent from the type information);
- a value that a client supplies for it is not applied (`EntityResourceUtils.apply`), and is ignored upon deserialisation;
- it is excluded from entity centres, the Web API and the Domain Explorer (`AbstractDomainTreeRepresentation.isExcluded`);
- a common property of a union entity is available to clients only if no union member annotates it with `@Invisible`; EQL and fetch models use it as a common property regardless;
- its audited values are invisible too: the generated audit-property carries the same annotation, so audit centres do not show them.
  After a change in `@Invisible` of a property that is, or was, audited, rerun `GenAudit`: the application does not start until the audit types agree with the audited type.

Use it for values that only the server should know, e.g. tokens and identifiers that grant access.
Such a property has no place on an entity master, as clients do not know of it; assign it in the server-side logic.
An entity that the server does not retrieve again, such as a selected entity of a centre action, has no values for its invisible properties: retrieve it again to read them, by ID if it has one, otherwise by the values that identify it (see *Invisible properties* in `reference.md`).
`@Invisible(centreOnly = true)` is a different thing: it only excludes a property from entity centres, the Web API and the Domain Explorer, and the property is serialised.
`AnnotationReflector.isInvisible` tells the two apart.

None of `key`, a composite key member and a union property of a union entity can be invisible: such an entity type is rejected with `EntityDefinitionException` upon instantiation (with strict model verification, i.e., in development and tests), and when the application starts (the serialiser is created, in any mode).
The key identifies an entity to clients, and its string representation appears in messages.
Keep a secret that identifies an entity in an invisible `@Unique` property outside of the key.
`@Invisible(centreOnly = true)` is accepted on all three; on a union property it excludes the paths through that property from entity centres and the Web API, while the entities of that union member remain values of the union entity (e.g., in autocompleters) and the property remains listed in the Domain Explorer.

**Logs** — values that are sufficient to use or to end a session (authenticators, series IDs, SSO session identifiers, tokens) are not written to logs.
Refer to them with `LogReference.of(value)` (the first 10 hexadecimal digits of the SHA-256 digest) and `Authenticator.logRef()`, which identify a value across log messages without disclosing it.

**Hash codes** — verify a hash code that was received from outside (e.g., the signature of an authenticator) with `SessionIdentifierGenerator.verifyRFC2104HMAC`, whose comparison takes the same time wherever the values differ, not with `String.equals`.

See *Values That Stay on the Server* in `reference.md` for deserialisation, entities without an ID, key members (including the positions of key members at clients) and meta-properties.

## Types of Attachments

`AttachmentUploaderDao` determines the type of an uploaded file from its content and name, and accepts it according to application property `attachments.allowlist`, or `AttachmentUploaderCo.ATTACHMENTS_DENYLIST` if the property is blank.

- Files with the extensions of programs, scripts, shortcuts, disk images and archives that cannot be inspected (`ATTACHMENTS_EXTENSIONS_DENYLIST`) are refused whatever their content is.
  To permit one, add it to the allowlist along with the type (e.g., `application/x-rar-compressed,.rar`).
- Archives are not accepted by default; permit them with `application/zip`, `application/x-tar` and `application/gzip`.
- Files in ZIP, TAR and GZIP archives are checked by the same rules as files that are uploaded by themselves, so permit the types that archives are expected to contain too.
- An archive is refused if it is encrypted (ZIP), cannot be read, contains another archive, has files that only some programs would extract, has more than 10,000 files and folders, or takes more than 30 seconds to inspect.

See *Types of Attachments* in `reference.md`.

## Replacement of Sessions

While a user works, `UserSessionDao.currentSession` replaces their session with a new one every few minutes, and the response carries the new authenticator.

- A replaced session remains valid until its successor is used, as a response may arrive late (a long-running request) or be lost.
  It is then *retired*: valid for a few more minutes (the duration of sessions of untrusted devices), without being replaced again.
- Several requests with the same authenticator may each receive a successor; these form a *generation*, which is retired as a whole once the browser has used a session of the next one.
- **Stolen authenticators**: an authenticator that is presented after its retired session has expired was most likely stolen, so all sessions of the user end, and a warning is logged.
  The user, who may be either party, logs in again.
- `AbstractWebResourceGuard` sends the authenticating cookie only if the authenticator has changed, and only if it is still current once the request has been processed (`IUserSession.isCurrent`).
  A response without the cookie is normal: the browser keeps the one that it has.
  Any other code that sends the cookie for an existing session must follow the same rule, or the user is mistaken for an adversary.
- A reverse proxy must pass requests on as they arrive (nginx: `proxy_request_buffering off`), or a long upload is mistaken for the use of a stolen authenticator.

See *Replacement of Sessions* in `reference.md`.

## SSO Session Contract

`ISsoSessionController` integrates SSO with an OpenID Connect Provider (OP) into the life cycle of application sessions; its Javadoc states the contract.

- **Session identifier** (`UserSession.sid`): unique to a session and unguessable — claim `sid`, or a random value where the OP provides none; never claim `sub`.
  A session without it is a password session, for which the controller is not called.
- **`refresh(sid)`** is called when an application session with `sid` is regenerated.
  Unsuccessful means refused: all application sessions with `sid` are removed.
  A failure to reach the OP is for the implementation to judge; report outcomes by the result, do not throw.
- **Expired sessions**: an expired application session with `sid` is regenerated after a successful refresh, unless it was retired, in which case its authenticator is treated as stolen (see *Replacement of Sessions* above).
- **`invalidate(sid)`** is called only when sessions are removed by `sid` (`clearAllWithSid`: logout, front-channel logout, an unsuccessful refresh).
  Removing SSO sessions that are left without application sessions by other operations is the responsibility of the implementation.
- **`tokens(sid)`**: only the ID token is used, as `id_token_hint` upon logout.

See *SSO Session Contract* in `reference.md`.

## Topic-Specific Gotcha

**Security tokens for main menu items and audit types are runtime-generated — do not hand-write them.**
For main menu items, see *Main menu item access* above.
`Re{E}_a3t_CanRead_Token` and `Re{E}_a3t_CanReadModel_Token` are generated at application startup by `ISecurityTokenGenerator` and served through `ISecurityTokenProvider`.
Persistent audit-entity types (`E_a3t_{n}`) and audit-prop types receive no tokens — users never query those directly.
See `auditing/reference.md` for the full generation design.
