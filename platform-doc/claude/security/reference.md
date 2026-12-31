# Security — Detailed Reference

For the token template table and `@Authorise` usage, see `quick-reference.md` in this directory.

## Domain-Centric Authorization

Authorization in TG is domain-centric: permissions are expressed as **security tokens** — classes whose names encode the protected entity and operation.
Tokens are declared once per (entity, operation) pair and applied to DAO methods and producers via the `@Authorise` annotation.
At runtime, an AOP interceptor checks the current user's role-token bindings against the annotated token before the method runs.

## Security Token Templates

| Template | Token Name Pattern | Purpose |
|----------|-------------------|---------|
| `SAVE` | `Entity_CanSave_Token` | Standard save (most common) |
| `SAVE_NEW` | `Entity_CanSaveNew_Token` | Save new only (specific cases) |
| `SAVE_MODIFIED` | `Entity_CanSaveModified_Token` | Save existing only (specific cases) |
| `DELETE` | `Entity_CanDelete_Token` | Deletion |
| `READ` | `Entity_CanRead_Token` | Reading data |
| `READ_MODEL` | `Entity_CanReadModel_Token` | Reading data model |
| `EXECUTE` | `Entity_CanExecute_Token` | Action execution; language support of DSL text editors |
| `MODIFY` | `Entity_CanModify_Property_Token` | Property-level modification |
| `MASTER_OPEN` | `Entity_CanOpen_Token` | Opening entity masters |
| `MASTER_MENU_ITEM_ACCESS` | `Entity_CanAccess_Token` | Compound master menu items |

Generally only `SAVE` is used. `SAVE_NEW` / `SAVE_MODIFIED` are for specific cases needing separate create vs update permissions.

## Declarative Authorization

Apply via `@Authorise` annotation on DAO methods and producers:
```java
@Override @SessionRequired @Authorise(Project_CanDelete_Token.class)
public int batchDelete(final Collection<Long> entitiesIds) { ... }
```

**Infrastructure:** `AuthorisationInterceptor` (AOP), `IAuthorisationModel`, thread-local scoping prevents nested redundant checks.

## Authorization Levels

- **DAO:** CRUD operations with appropriate tokens
- **Producer:** Entity creation/opening
- **Property:** Fine-grained access for sensitive properties
- **Action:** Business process execution

## Master-Open Token Enforcement

Token enforcement for master opening differs by master kind: simple-master opens go through a platform convention-based lookup, compound-master opens go through an explicit `@Authorise` annotation on the application's producer.

### Simple master (and action-entity simple master)

Opened via `EntityEditAction` / `EntityNewAction` (`AbstractEntityManipulationAction` subtypes built by `StandardActions.EDIT_ACTION` / `NEW_ACTION`).
The platform producer `EntityManipulationActionProducer.provideDefaultValues` calls `TokenUtils.authoriseOpening(entityTypeSimpleName, authorisation, securityTokenProvider)` and rethrows on failure via `ifFailure(Result::throwRuntime)`.
The lookup probes three simple names in order — first hit authorises:

```java
// TokenUtils.authoriseOpening — pseudocode
findToken(entityTypeSimpleName + "Master",                 MASTER_OPEN, provider);  // <Entity>Master_CanOpen_Token
findToken("Open" + entityTypeSimpleName + "MasterAction",  MASTER_OPEN, provider);  // Open<Entity>MasterAction_CanOpen_Token
findToken(entityTypeSimpleName,                            EXECUTE,     provider);  // <Entity>_CanExecute_Token
```

`MASTER_OPEN` formats as `%s_CanOpen_Token` (per `Template.MASTER_OPEN`).
`EXECUTE` formats as `%s_CanExecute_Token`.
Names are resolved against `ISecurityTokenProvider`; if none of the three matches a loaded class, the open fails at runtime with `ERR_TOKEN_NOT_FOUND.formatted(MASTER_OPEN, entityTypeSimpleName)` — silent at compile time, easy to miss in PR review.

The probe is permissive: any of the three name forms is accepted, so the lookup matches regardless of whether the application has declared a simple-master token, an open-compound-master token, or a `_CanExecute_Token` for the entity type.

### Compound master

Opened via the application's `Open<Entity>MasterAction` (built by `Compound.openEdit` / `Compound.openNew`).
The producer extends `AbstractProducerForOpenEntityMasterAction`, whose platform-level `provideDefaultValues` does **not** invoke `TokenUtils.authoriseOpening` and does **not** discover a token by convention.

Authorisation is only enforced if the application's concrete producer subclass annotates its `provideDefaultValues` override:

```java
@Override
@Authorise(OpenRosterProfileMasterAction_CanOpen_Token.class)
protected OpenRosterProfileMasterAction provideDefaultValues(final OpenRosterProfileMasterAction openAction) {
    return super.provideDefaultValues(openAction);
}
```

Without that annotation the open is unguarded.
This is a frequent oversight when scaffolding compound masters — the token class can exist on the classpath and even be wired into release SQL, yet `Open<Entity>MasterAction` opens without authorisation because nothing references the token class.

### Compound master menu item access

The compound-master open token only governs whether the master *opens*; activating individual menu items inside the master is governed independently per menu item.
Each menu item is an action entity `<Entity>Master_Open<M>_MenuItem` extending `AbstractFunctionalEntityForCompoundMenuItem`, with its own companion and DAO.
When the user activates a menu item, the platform persists the menu-item entity by calling `save()` on the DAO; that `save()` invocation is the authorisation gate.

The application's menu-item DAO must annotate `save()` with `@Authorise(<Entity>Master_Open<M>_MenuItem_CanAccess_Token.class)` (template `MASTER_MENU_ITEM_ACCESS`, format `%s_CanAccess_Token`).
Tokens conventionally live in `security/tokens/compound_master_menu/`.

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

The same silent-failure mode applies as for the compound-master open: the platform does not probe the menu-item token by convention, so a missing `@Authorise` leaves the menu item freely accessible to anyone who can open the master.
PR review for a new menu item should check three artefacts: the menu-item entity / companion / DAO triple, the access-token class file, and the `@Authorise` annotation on `save()`.

### Language support of DSL text editors

The editor declared with `asDslText(FormulaSupport.class)` calls the language support on the server while the user types (see *DSL Text Editor* in `web-ui/reference.md`).
These requests are served by `DslResource`, and are authorised by a token for the language support, whose name consists of the simple name of the class and `_CanExecute_Token` (template `EXECUTE`):

```java
public class FormulaSupport_CanExecute_Token implements ISecurityToken {
    private static final String ENTITY_TITLE = "Formula Support";
    public static final String TITLE = Template.EXECUTE.forTitle().formatted(ENTITY_TITLE);
    public static final String DESC = Template.EXECUTE.forDesc().formatted(ENTITY_TITLE);
}
```

- **One token per implementation.**
  An implementation that is used by several editors, or in several masters, has one token.
  Simple names of implementations should therefore be unique.
- **The token is found by convention.**
  A missing token is an error of the application: requests of all users are refused with status 403, which is logged as an error, and the editor remains an editor of plain text.
- **It does not depend on access to the master.**
  Grant it to all roles that can open the masters with such editors, incl. those that only view the text, whose colours come from the same requests.
- **It protects the language support, not the property.**
  Saving is governed by the tokens of the entity, and `DslTextValidator` refuses an incorrect text for everyone, whether or not they have the token.

`DslResource` is subject to authentication and CSRF protection, as other resources are, and determines whether the user is authorised before it reads the body of a request.
The implementation is found by the entity type and the property in the URI among the registered masters, so a request cannot name a class.
A persisted entity is retrieved with the data filter; if it is not visible to the user, the response is the same as for an entity that does not exist.

The values of an entity that has not been saved come from the client, incl. references to other entities.
An implementation that finds data by such values, e.g., to offer names and descriptions of parameters, should retrieve it with the data filter (`setFilterable(true)` for a query, or companion methods that apply it), so that completions do not disclose what the user may not see.

`AbstractExpressionSupport` reports properties that users cannot see, such as those with `@Invisible`, as non-existent.
The Expression Language itself accepts them, so validate expressions that come from users with `DslTextValidator`.

### Where to declare each token

Which name to declare for a given entity depends on the master kind and on whether the entity is persistent or an action entity.
See *Master Kinds and Open Tokens* in `web-ui/quick-reference.md` for the matrix and the action-entity nomenclature note.

For compound masters specifically, the application owes the platform two layers of declared security:
1. **Open the master:** `Open<Entity>MasterAction_CanOpen_Token` + `@Authorise` on `Open<Entity>MasterActionProducer.provideDefaultValues`.
2. **Access each menu item `M`:** `<Entity>Master_Open<M>_MenuItem_CanAccess_Token` + `@Authorise` on the menu-item DAO's `save()`.

All declared tokens must also be wired into release SQL with the appropriate role associations.

## CSRF Protection

Web UI requests are authenticated by the `authenticator` cookie, which is `Secure`, `HttpOnly` and `SameSite=Lax` (`AbstractWebResourceGuard.mkAuthenticationCookie`).
Restlet's `CookieSetting` has no `SameSite` support, so the attribute is appended to the cookie path, which Restlet writes verbatim for version-0 cookies; `AbstractWebResourceGuardCookieTest` verifies the rendered `Set-Cookie` header.
`CsrfProtectionFilter` (`platform-web-resources`, package `web.filters`) rejects requests with unsafe methods (`POST`, `PUT`, `DELETE`, `PATCH`) with `403` when `Sec-Fetch-Site` is `same-site`/`cross-site`, or, without `Sec-Fetch-Site`, when `Origin` does not match the request host (`X-Forwarded-Host` takes precedence over the host of the request).
Unsafe requests without either header are rejected; non-browser clients authenticating with the session cookie must send `Origin` matching the application host.
A reverse proxy in front of the application must either preserve `Host` (e.g., nginx with `proxy_set_header Host $host`) or send the original host in `X-Forwarded-Host`; the standard `Forwarded` header is not read.
Otherwise, legitimate requests from browsers without `Sec-Fetch-Site` are rejected, which the filter logs as "Rejected a potentially forged cross-site request".
Web API resources authenticated by headers (e.g. API keys) and attached to the `Component` default host are not affected.

`AbstractWebUiResources` wires the filter in front of the resource guard, so every resource registered in `registerDomainWebResources` is covered.
`CsrfProtectionWiringTest` verifies this wiring end to end: with a valid session cookie, a cross-site `POST` to a guarded resource is rejected before authentication, while a same-origin `POST` and a cross-site `GET` reach it.
Resources that an application attaches elsewhere — e.g. to the `Component` default host, as with the login, logout and password reset resources — are outside this filter.
The factories of the login and password reset resources (`LoginResourceFactory`, `LoginInitiateResetResourceFactory`, `LoginCompleteResetResourceFactory`) apply the same check with `CsrfProtectionFilter.rejectIfForged`, which protects against login CSRF, where another site signs the victim in to the account of an attacker.
`LogoutResourceFactory` does not apply the check: `LogoutResource` handles `GET` only, as identity providers call it cross-site for front-channel logout.

## Login Lockout and Password Reset Cooldown

Both are held in memory by `@Singleton` services in `platform-web-resources` (package `web.resources.webui`): they apply per application server and start afresh when it restarts.
Both measure time with a Guava `Ticker`, which tests replace with a manual one (see `testing/quick-reference.md`).

**Login attempts** — `LoginResource` passes each attempt through `LoginAttemptTracker`, keyed by username (case-insensitive), which determines the response:
- the first `FAILED_ATTEMPTS_BEFORE_BLOCK` (2) failed attempts are denied (`400`);
- each further failed attempt blocks the username for `BLOCK_TIME_SECONDS` (15), and an attempt within that time is blocked (`412`) without authentication, is not counted, and restarts the block time;
- the `LOCKOUT_THRESHOLD`-th (6th) counted failed attempt is denied (`400`), and counting starts afresh; a successful attempt resets the count.

Attempts with every username are tracked alike, in one cache bounded by `MAX_TRACKED_USERNAMES`, so that neither the responses nor eviction from the cache disclose which usernames identify accounts.
Lockout is decided separately and is not reflected in the response: for an account that can sign in with a password, the `LOCKOUT_THRESHOLD`-th failed authentication within `LOCKOUT_WINDOW_HOURS` (24) locks the account out.
These counts are kept only for such accounts and are not evicted, so that a flood of attempts with other usernames cannot reset them.

**Lockout** — `IUser.lockoutUser` deactivates the account and removes its secret, but only for an account that can sign in with a password (`IUser.canSignInWithPassword`); accounts restricted to SSO in the SSO authentication mode are not affected.
`LoginResource` requests the lockout from `AccountLockout`, which performs it asynchronously on a thread of its own, so that the response time of the attempt does not disclose that the username identifies an account.
Deactivation saves the user, which requires a current user: `AccountLockout` sets `SU` as the current user for the lockout and clears it afterwards.
Lockouts are queued in memory and performed one at a time; a lockout requested for a username while one is queued or in progress for it is not queued again, so at most one lockout per account is queued or in progress.
Until a lockout is performed, typically within milliseconds, further attempts with the username are tracked as usual, and are authenticated unless the username is blocked.
The secret is removed in a separate transaction, so that the account can no longer sign in with a password even if its deactivation fails.
A locked-out user regains access when an administrator activates the account again, which starts the password reset procedure.

**Password reset** — `LoginInitiateResetResource` initiates a reset at most once per user within `PasswordResetCooldown.COOLDOWN_IN_MINUTES` (5), keyed by user ID, so the cooldown applies whether the user is identified by username or email.
A reset link remains valid for `UserSecretCo.RESET_UUID_EXPIRATION_IN_MINUTES` (15).
A link that remains valid for at least `LoginInitiateResetResource.MIN_REUSED_LINK_VALIDITY_IN_MINUTES` (5), and no longer than a new link would be, is sent again instead of being replaced, so that repeated requests do not invalidate a link the user has received; its expiry is not extended.
A link with a longer validity, such as the 24-hour activation link for a new user, is replaced with a new reset link, rather than sent again in reply to a reset request.
Requests for a user in cooldown and for an unknown user receive the same response and the same response-time adjustment, so that the response does not disclose whether an account exists.
Expiry of reset links and user sessions is computed with `serverNow()`, not `now()` (see gotcha 11 in `CLAUDE.md`).

## Values That Stay on the Server

### Invisible properties

`@Invisible` (without `centreOnly`) makes a property invisible: its value is not available to clients.
`AnnotationReflector.isInvisible(Field)` and `isInvisibleProperty(Class, CharSequence)` are the predicates for it: serialisation, the application of values from clients and meta-properties use them.
Entity centres, the Web API and the Domain Explorer check for the annotation itself, as `centreOnly` properties are excluded from them too.

**Serialisation** — `EntitySerialiser.createCachedProperties` leaves invisible properties out of the properties of an entity type.
This one list drives the serialiser (`EntityJsonSerialiser`), the deserialiser (`EntityJsonDeserialiser`) and the type information for clients (`EntityType`), so that:
- the value and the meta-information of an invisible property are never serialised, for instrumented and uninstrumented entities, whether or not the property is fetched;
- the type information does not describe the property;
- a value supplied for the property in the JSON of an entity is ignored.

**Deserialisation** — an entity received from a client has no values for its invisible properties.
The deserialiser represents them by the ID of the entity alone.
For an entity with an ID they are proxied, as properties that were not fetched: the values exist, but are not known, and reading or assigning one fails with `StrictProxyException`, rather than yielding `null` or replacing a value that is not known.
For an entity without an ID they are not proxied: they are left without values, so that the server-side logic can assign them.
An entity without an ID is a new one, or a retrieved one that has no ID, such as a synthetic entity whose model yields none.

**Entities of masters** — the entity of a master, and the master entity of a centre context (`CentreContext.masterEntity`), is restored on the server for every request (`EntityRestorationUtils.createValidationPrototype`).
A persisted entity is refetched by ID, so its invisible properties have their values, if the fetch model includes them.
A new entity is produced once, serialised, and restored from what the client sends back (`originallyProducedEntity` of `SavingInfoHolder` and `CentreContextHolder`).
Hence, a value that a producer assigns to an invisible property of a new entity is not retained until the entity is saved.
Assign invisible properties upon saving, in the companion.

**Other entities of a centre context** — the selected entities (`CentreContext.selectedEntities`, which include the current entity), the chosen entity (`chosenEntity`) and the instance-based continuation (`instanceBasedContinuation`) are not refetched.
`CentreResourceUtils.createCentreContext` passes them to the server-side logic, such as the producer of an action, as the client sends them back.
Their invisible properties have no values, even if the centre fetches them (e.g., with `setFetchProvider`):
- for an entity with an ID they are proxied, so reading one fails with `StrictProxyException`;
- for an entity without an ID, such as a synthetic entity whose model yields no ID, they are `null`.

To read an invisible property of such an entity, retrieve the entity again with the property: by ID if it has one, otherwise by the values that identify it.
Without an ID there is no exception to signal the missing value, as `null` is indistinguishable from an empty one.

**Values from clients** — `EntityResourceUtils.apply` does not apply a value supplied for an invisible property, touched or not, and logs a warning, as the Web UI never sends one.

**Entity centres and the Web API** — `AbstractDomainTreeRepresentation.isExcluded` excludes invisible properties, including those with `centreOnly = true`, so they can be neither selection criteria nor result-set properties, and have no GraphQL fields.

**Domain Explorer** — the data for the Domain Explorer is generated with the same rule (`DomainMetadataModelGenerator.generateDomainPropsData` skips the properties that `isExcluded` excludes).
Hence, a property annotated with `@Invisible`, in either form, is not listed among the properties of its entity type there.
A key member with `centreOnly = true` is absent too, so the Domain Explorer lists the key of its entity type without that member: the key order of the remaining members has a gap.
The rule applies to the properties of entity types.
Union properties are listed as sub-properties of each persistent property typed with their union entity, without that rule, so a union property with `centreOnly = true` remains listed.

**Common properties of union entities** — a property that is common to the members of a union entity is declared by each member, so the members may annotate it with `@Invisible` differently.
A client reads a common property from the active entity of a union entity, which may be of any member type, hence a common property is available to clients only if no member hides it:
- the type information for a union entity (`_unionCommonProps` and its `_props`) names the common properties that are not invisible in any member (`EntitySerialiser.commonPropertiesForClients`);
- `isExcluded` excludes a common property that any member annotates with `@Invisible`, in either form, from entity centres and the Web API; other lookups of the annotations of a common property resolve to the first union member.

`Finder.streamUnionCommonPropertyFields` provides the declarations of a common property in all members.
For the server-side logic such a property remains a common property (`AbstractUnionEntity.commonProperties`): EQL, fetch models and domain metadata refer to it through the union entity as to any other.
A property that is reached through a union member (`union.member.prop`) is that of the member.

**Keys and union properties** — none of the properties that identify an entity can be invisible: property `key`, a composite key member, and a union property of a union entity (`AnnotationReflector.isInvisibleIdentifyingProperty`).
The key of an entity identifies it to clients, which compose it from all key members, and the server represents, compares and hashes an entity by its key (`toString`, `equals`, `hashCode`, `compareTo`).
An entity that returns from a client with a part of its key proxied would fail in all four with `StrictProxyException`, e.g., as a selected entity of a centre action.
A union entity takes its `id`, `key` and `desc` from its active union property, so one with an invisible active property would reach a client, and return, with no active property at all.
Hence, such an entity type is rejected with `EntityDefinitionException` (`INVISIBLE_IDENTIFYING_PROPERTY_MSG`) in two places:
- `AbstractEntity.setMetaPropertyFactory`, when an instrumented entity is instantiated (Guice reports it as `ProvisionException` with that cause).
  This check is part of strict model verification (`AbstractEntity.isStrictModelVerification`), which is in effect during development and in tests, and is relaxed in deployment for performance (`useNonStrictModelVerification`);
- the constructor of `EntitySerialiser`, when a serialiser is created for the types of an application, i.e., when the application starts.
  This check runs once per entity type, in any mode, and covers types whose entities are only ever retrieved uninstrumented.
  A type generated at runtime is verified once as well, when it is registered (`TgJackson.registerNewEntityType`).

The string representation of an entity includes its key, and is used in messages that reach clients, so a key is not a place for a secret in any case.
Declare a value that only the server should know as an invisible property outside of the key, with `@Unique` if it identifies the entity, and compose the key from properties that clients may know.
`@Invisible(centreOnly = true)` is accepted on a key, a key member or a union property, as such a property is serialised.
On a union property it excludes the property, and the paths through it, from entity centres and the Web API (`isExcluded` excludes the descendants of an excluded property).
The entities of that union member remain values of the union entity: an autocompleter for the union entity offers them, as it queries all union members.

**Meta-properties** — `MetaProperty.isVisible()` is `false` for an invisible property.
The attribute is determined by the definition of a property, with the same predicate as serialisation, and cannot be changed at runtime.
`key` of an entity with a composite key is not visible either.

**Auditing** — generic auditing records the values of invisible properties as those of any other property, and keeps them on the server.
The audit-property generated for an audited property is annotated with `@Invisible` as the audited property is (including `centreOnly`), in the persistent audit-entity types and in the synthetic one, which is the type that audit centres query and whose instances are serialised.
Audit centres have neither criteria nor columns for such audit-properties; a change to an invisible property is still reported among the changed properties of an audit record, by name.
Annotate an invisible property with `@DisableAuditing` in addition where its values should not be kept in audit records at all.
Audit types are generated sources: after a change in `@Invisible` of a property that is, or was, audited, run `GenAudit` again.
With auditing enabled, an application does not start while its audit types disagree with an audited type on this annotation (see `auditing/reference.md` § *Invisible properties*).

**`@DenyIntrospection`** is a different mechanism, and does not affect serialisation.
On an entity type, it excludes the type from domain introspection: from entity centres (`AbstractDomainTreeRepresentation.isExcluded`, for the type itself and for properties of that type), the Web API (`GraphQLService`) and the Domain Explorer.
An entity type annotated with it cannot have an entity centre.
On a property, it only prevents the property from being modelled with `PropertyDescriptor`; the property remains available to entity centres and the Web API.

### Sensitive values in logs

An authenticator (the value of the authenticating cookie), its series ID and an SSO session identifier (`UserSession.sid`) are each sufficient to act on a session: to use it, or, with `/logout?sid=`, to end it.
Tokens of identity providers are of the same kind.
None of them is written to logs.

`LogReference.of(value)` returns a reference to such a value: the first 10 hexadecimal digits of its SHA-256 digest, or `none` for an absent value.
`Authenticator.logRef()` returns the username and a reference to the value of the authenticator; `Authenticator.toString()` returns the value itself, and must not be logged.
`UserSessionDao`, `LogoutResource` and `SseServlet` log references only.
A reference is the same for the same value, so log messages about one session can be related, and the reference of a known value can be computed to find them.

### Verification of hash codes

An authenticator carries a hash code of its token (HMAC-SHA256 with the session hashing key), by which its authenticity is verified.
A hash code that was received from outside is verified with `SessionIdentifierGenerator.verifyRFC2104HMAC(data, key, hmac)`, as `UserSessionDao.currentSession` and `SseServlet` do.
A missing hash code (`null`) is not verified, and a `data` or `key` that is `null` results in `SignatureException`, as for `calculateRFC2104HMAC`.
The time that its comparison takes does not depend on the position at which the presented hash code differs from the expected one.
A comparison that returns at the first difference (`String.equals`) could be used to work out the expected hash code from response times, one character at a time.

## SSO Session Contract

`ISsoSessionController` is the contract by which an application, or a library for it, integrates Single Sign-On (SSO) with an OpenID Connect Provider (OP) into the life cycle of application sessions (`UserSession`).
The platform calls it; the default implementation does nothing.
An SSO session is what an implementation keeps for a session identifier, tokens in particular.
The Javadoc of the interface is the full statement of the contract; this section summarises it.

### Session identifiers

An application session that was started by SSO has a session identifier (`UserSession.sid`), which the implementation supplies to `IUserSession.newSession(user, isDeviceTrusted, sid)`.
A session without one (`sid` is `null`) is a password session: the platform does not call the controller for it, and rejects it once it has expired.
An SSO session that has expired is still regenerated, but only after its refresh has been successful.

The identifier marks a session as started by SSO, is the key by which an implementation keeps the SSO session, and identifies the sessions to end in a front-channel logout request of the OP, `/logout?sid=...`, which is not authenticated.
Hence, it must be unique to a session and unguessable.
Claim `sid` of an ID token is such an identifier; where the OP provides none, an implementation generates a random one when the session is established.
An identifier of a person, such as claim `sub`, is unsuitable: all sessions of that person would share it, and anyone who knows it could end them.

A generated identifier never has to be part of a request: upon logout in the application, the session is identified by its authenticator, and the identifier is read from the session.
Logout that is initiated by the OP requires an OP that issues `sid`: the OP makes the front-channel request from a page of its own, so the browser does not include the authenticator cookie (`SameSite=Lax`), and without `sid` nothing identifies the sessions to end.
The application then finds out at the next refresh, and only if the OP refuses it.

### When the controller is called

| Method | When | Notes |
|---|---|---|
| `refresh(sid)` | An application session with `sid` is regenerated: a request whose authenticator is not in the session cache (`UserSessionDao.currentSession`) | `sid` is never `null` |
| `invalidate(sid)` | Application sessions are removed by `sid` (`IUserSession.clearAllWithSid`): logout, a front-channel logout request, an unsuccessful refresh | Called before the sessions are deleted, within the same transaction; an exception is logged and does not prevent the deletion. If it fails after joining that transaction (e.g., with `@SessionRequired`), the transaction is rolled back with its changes, and the sessions are deleted in a new transaction. `sid` may be any value, as a front-channel request is not authenticated, and the call may be repeated |
| `tokens(sid)` | Logout of an application session with `sid`, before it is removed | Only the ID token is used, as `id_token_hint` in the redirect to the sign-out URI of the OP; the refresh and access tokens are for an implementation's own use, and may be placeholders |

### Results of `refresh`

- A successful result keeps the application sessions with `sid`: the session is regenerated, and the SSO session is refreshed again at the next regeneration.
- An unsuccessful result ends them: the platform removes all application sessions with `sid`, and calls `invalidate`.
  The request is denied, even if the removal fails.
  It is for a refusal by the OP, and for an SSO session that does not exist.
- A failure to obtain an answer (the OP is unreachable, a timeout) is for the implementation to judge.
  Reported as unsuccessful, it ends the sessions of every user whose application session is regenerated during an outage of the OP.
  Reported as successful, it keeps a session without a confirmation by the OP, so an implementation does that only for as long as it is prepared to go without one (e.g., for a limited time since the last confirmation).
- Outcomes are reported by the result, not by exceptions.
  An exception, or a `null` result, is logged as an error, and ends no session: the request proceeds with the previous session, unless that has expired, in which case the request is denied.
  An unsuccessful result is logged (with a log reference to `sid`, see *Sensitive values in logs*) before the sessions are removed.
- The order of the refresh and the regeneration depends on whether the application session has expired.
  One that has not expired is regenerated first, so that requests made at the same time find the regenerated session in the cache: by the time of the refresh the regenerated session has been saved, and the expiry time of the previous one has been changed.
  One that has expired is not valid unless the OP confirms the SSO session, so it is refreshed first, and regenerated only if the result is successful.
  Requests made at the same time with the same authenticator each wait for their own refresh; a request that finds the session regenerated by another one in the meantime (in the cache) proceeds with it, instead of regenerating the session once more.
  After an exception or a `null` result, nothing is changed (no session is saved or cached, and the session remains expired), and the requests that follow are denied as well, until a refresh is successful.
- A session that is removed while it is being regenerated (e.g., by a logout, or together with all sessions of its user) does not come back.
  The refresh of an expired session may take a while, and its regeneration follows the refresh, so the removal is detected after the regeneration (the session presented no longer exists): the regenerated session is removed, and the request is denied.
  A session that has not expired is regenerated before the refresh, so a removal by user or by `sid` during the refresh covers the regenerated session, which has the same user and `sid`.

### SSO sessions without application sessions

Only the removal of sessions by `sid` calls `invalidate`.
The other operations of `IUserSession` that remove sessions (`clearSession`, `clearAll`, `clearUntrusted`, `clearExpired`), and the removal of all sessions of a user upon a suspected theft of an authenticator, may leave an SSO session without an application session that refers to it.
Such an SSO session cannot be used through the application, but its tokens remain stored.
Removing such sessions is the responsibility of an implementation.
An SSO session is established before its first application session, so an implementation tells a session that is being established from an abandoned one by the time it was established or last refreshed.

### Tests

`SsoSessionControllerForTesting` (test sources of `platform-dao`) is the controller of the platform test configuration.
It records the identifiers it is called with (`refreshedSids()`, `invalidatedSids()`), refuses refreshes on request (`refuseRefresh(true)`), can make a refresh throw or return `null` (`failRefreshWith`, `omitRefreshResult`), runs an action at the next refresh (`beforeNextRefresh`), and can make invalidation fail.
`UserSessionSsoSessionControllerCallsTestCase` and `LogoutResourceSsoTest` test when the platform calls the controller.

## Runtime-generated tokens for audit types

Security tokens for audit types (`Re{E}_a3t_CanRead_Token`, `Re{E}_a3t_CanReadModel_Token`) are generated at application startup by `ISecurityTokenGenerator` and served through `ISecurityTokenProvider`.
Only the synthetic audit-entity side receives tokens — persistent audit-entity types (`E_a3t_{n}`) and audit-prop types do not, because users never query those directly.
Only `CanRead` and `CanReadModel` are generated — no `CanSave` or `CanDelete` — because audit records are immutable from the user's perspective.

Consequences:
- Do not commit hand-written `Re{E}_a3t_*_Token` classes.
  If you see them in an application module under `security/tokens/`, they are remnants of a pre-generic-auditing design and should be deleted.
- Dynamic token retrieval now goes through `ISecurityTokenProvider` rather than `Class.forName` — requests for tokens that are not in the provider are stricter than before, and an application using tokens outside the provider may break.
- To customise audit-token generation or inject extra tokens, extend `SecurityTokenProvider` and override the appropriate methods.

For the full token generation design, see `auditing/reference.md`.
