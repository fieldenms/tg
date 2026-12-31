# Security — Detailed Reference

For the token template table and `@Authorise` usage, see `quick-reference.md` in this directory.

## Domain-Centric Authorization

Authorization in TG is domain-centric: permissions are expressed as **security tokens** — classes whose names encode the protected entity and operation.
Tokens are declared once per (entity, operation) pair and applied to DAO methods and producers via the `@Authorise` annotation.
At runtime, an AOP interceptor checks the current user's role-token bindings against the annotated token before the method runs.

## Security Token Templates

| Template | Token Name Pattern | Label | Purpose |
|----------|-------------------|-------|---------|
| `MAIN_MENU_ITEM_ACCESS` | `MiEntity_MainMenuCanAccess_Token` | Can Access · main menu | Main menu items (generated) |
| `MASTER_MENU_ITEM_ACCESS` | `Entity_CanAccess_Token` | Can Access · master menu | Compound master menu items |
| `MASTER_OPEN` | `Entity_CanOpen_Token` | Can Open | Opening entity masters |
| `READ` | `Entity_CanRead_Token` | Can Read | Reading data |
| `READ_MODEL` | `Entity_CanReadModel_Token` | Can Read Model | Reading data model |
| `SAVE` | `Entity_CanSave_Token` | Can Save | Standard save (most common) |
| `SAVE_NEW` | `Entity_CanSaveNew_Token` | Can Save New | Save new only (specific cases) |
| `SAVE_MODIFIED` | `Entity_CanSaveModified_Token` | Can Save Modified | Save existing only (specific cases) |
| `DELETE` | `Entity_CanDelete_Token` | Can Delete | Deletion |
| `EXECUTE` | `Entity_CanExecute_Token` | Can Execute | Action execution; language support of DSL text editors |
| `MODIFY` | `Entity_CanModify_Property_Token` | Can Modify property | Property-level modification |
| `READ_PROP` | `Entity_CanRead_Property_Token` | Can Read property | Property-level reading in centres and with the Web API |

Generally only `SAVE` is used. `SAVE_NEW` / `SAVE_MODIFIED` are for specific cases needing separate create vs update permissions.

A `READ_PROP` token is specified with `@Authorise` on the property, and guards its values in centres and with the Web API (`TokenUtils.authorisePropertyReading`).
It guards the totals (`withSummary`) of the column with the property too, in the centre and on its Home card: the server does not compute them for a user without the token.
A total is guarded by the property of its column, whatever properties its expression refers to.
So a total that refers to a guarded property belongs under the column with that property, e.g., `SUM(price)` under `price`, as under another column it is provided to everyone who can run the centre.
In a centre, the token is checked for columns and for criteria.
It is not checked for properties that are retrieved in addition to them, so do not use a guarded property in any of the following, as they provide its values to everyone who can use the centre or the autocompleter:
- the tooltip of another column (`withTooltip`);
- a custom fetch provider of a centre (`setFetchProvider`);
- an additional property of an autocompleter, in a centre or in a master (`withProps`).

Entity Masters do not check it either, so whoever may open a master sees all values in it, see *Values with restricted access* below.

`Template.of(tokenType)` returns the template of a token, which is identified by the simple name of the token class, whether the class is hand-written or generated.
The name may have nothing in place of the entity, as in the default tokens `_CanRead_Token` and `_CanReadModel_Token`.
A token whose name matches no pattern, such as a module token or a token for a specific purpose, has no template.

A new template needs a class-name format that does not overlap with the others, which `TemplateTest` checks, and a label (`Template.label()`), which names the template in the Security Matrix.
The matrix lists templates in the order of their declaration.

### Values with restricted access

If only some of the users who may open a master may see certain values in it, such as costs, move these values to a separate entity.
This way, access to them is granted separately from access to the rest of the record.

1. Define a persistent entity with a one-to-one relationship, i.e. with the main entity as its key, e.g., `@KeyType(WorkOrder.class)` for `WorkOrderCost`.
2. Embed its master into the compound master of the main entity as a menu item of its own.
3. Guard it with its own tokens:
   - `<Entity>Master_Open<M>_MenuItem_CanAccess_Token` for the menu item, see *Compound master menu item access* below;
   - `CanSave` for changing the values;
   - `CanRead` and `CanReadModel` for centres and the Web API.

Do not include the restricted values in the fetch model of the main entity, as they would be provided together with it.
Where a centre for the main entity shows such values, guard each of them with a `READ_PROP` token on the property that the column refers to.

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

### Recent records

`RecentRecordsResource` provides the keys and descriptions of the records that a user opened last, for any ids that a client sends of the types that the application includes into recent records (see *Recent records* in `web-ui/reference.md`).
It leaves a record out, without an error, unless the user could open its master, which is the one that link `#/master/<type>/<id>` opens:

| What | How opening the master checks it | How the resource does |
|---|---|---|
| Token of a simple master | `TokenUtils.authoriseOpening` in the producer of `EntityEditAction` | The same, once per entity type |
| Token of a compound master | `@Authorise` on `provideDefaultValues` of the producer of the opener | The token of that annotation, once per entity type; without the annotation, records are provided to everyone, as the master opens for everyone |
| Data filter (`IFilter`) | `EntityRestorationUtils.findByIdWithFiltering` | The query for the keys and descriptions is filterable |
| Further restrictions in the producers of the opener and of the entity | While the master is being opened | Not checked |

Hence, the key and the description of a record can be provided to a user whom only the code of a producer does not let open it.
Restrict access to such entities with `IFilter` if their keys and descriptions are confidential.

`CanRead` of the entity type does not matter here, as it does not for masters.

A request may have at most 50 records (`RecentRecordsResource.MAX_RECORDS`), while clients keep 10.
Each identifier is a parameter of a query, and SQL Server allows about 2,100 of them, so a request with more is refused with status 400 before any query is executed.

## Main Menu Item Access

Access to the items of the main menu is granted per role, by a security token per menu item.
These tokens have template `MAIN_MENU_ITEM_ACCESS` with class-name format `%s_MainMenuCanAccess_Token`, which tells them apart from the tokens of compound-master menu items (`%s_CanAccess_Token`).

### Generation

The tokens are generated once the Web UI is configured:

1. `IBasicWebApplicationServerModule.initWebAppWithoutCaching` calls `IWebUiConfig.registerMainMenuItemTokens()` right after `initConfiguration()`.
   During development, `AppIndexResource` does the same after it reloads the configuration.
2. The menu builders provide a `MainMenuItemTokenSpec` per menu item: the type that identifies the item, its title and the parent token.
3. `ISecurityTokenProvider.registerMainMenuItemTokens(...)` generates the tokens with `ISecurityTokenGenerator.generateMainMenuItemToken(...)` and adds them to the tokens it serves.
   `SecurityTokenProvider` keeps its tokens by name, by simple name and as a tree in one immutable record, which a registration replaces with one write, so a request served meanwhile sees all tokens of either the previous registration or the new one.

| | |
|---|---|
| Name | `${tokens.package}.main_menu.<ItemType>_MainMenuCanAccess_Token` |
| `<ItemType>` | the menu item type of an entity centre (`Mi…`), the entity type of an entity master, or the class of a custom view |
| Title | `Main Menu: Group › Item Can Access`; the group is left out for an item outside a group, and for an item whose group declares the parent token |
| Parent | the token declared by the group of the item, otherwise by its module; without either, the token is at the top level of the Security Matrix |

- Items identified by the same type share a token: an item in both the desktop and the mobile menus, or one listed in several modules.
  Its title and parent come from the first such item, in the order of the desktop menu followed by the mobile menu.
- Application startup fails if two items are identified by different types with the same simple name.
- If an application declares a token class with the name of an item's token, that class is used, and no token is generated for the item.
- An item without a view has no token, and so is never shown.
- Renaming the type that identifies an item renames its token, so the grants need to be renamed in `SECURITYROLEASSOCIATION_` by a release script, before the new version is started.
  Favourites and saved orders refer to the type too, and need to be renamed by the same script, see *Menu settings of a user* in `web-ui/reference.md`.
- Removing an item, or renaming its type without such a script, leaves grants of a token that does not exist.
  `SecurityRoleAssociationCo.findAllAssociations()`, which runs whenever the Security Matrix is opened, deletes such grants, and logs the name of each token followed by the keys of its roles (`MSG_DELETED_SECURITY_ROLE_ASSOCIATIONS_WITH_NON_EXISTING_TOKENS`), from which they can be restored.

Processes without the Web UI, such as DAO tests, do not have these tokens.
They should not call `SecurityRoleAssociationCo.findAllAssociations()` on a database with menu-item grants, as it deletes the associations with tokens that are not registered.

### Authorisation

| What | Rule |
|---|---|
| Main menu (`AccessibleMenuProvider`, `MenuProducer`) | An item is served if its token is granted to at least one active role of the user. Groups without accessible items are left out. Modules without accessible items are kept with no items. Tile actions are not filtered. |
| Centre in the main menu | Its menu-item token alone authorises running, paging, refreshing, exporting and actions on all matching entities (`TokenUtils.authoriseCentreReading`). `CanRead` of its entity type is neither needed nor sufficient. Hence, once the token is revoked, the centre can no longer be run in a browser tab that was opened earlier. Criteria for properties guarded by `@Authorise` are authorised in addition. |
| Any other centre, e.g., embedded | `CanRead` of its entity type; for a centre embedded in a compound master, besides the access token of the compound-master menu item. If a centre in the main menu is also embedded under the same menu item type, the rule above applies to both. |
| Custom view in the main menu | `CustomViewResource` responds with status 403, unless its menu-item token is granted. |
| Master in the main menu | Authorised by its own tokens. |
| Web API | `CanRead` of the entity type to query its data (`RootEntityFetcher`), and `CanReadModel` for the fields of the type, of which only `id` is available without it, as well as the `READ_PROP` tokens of guarded properties (`FieldVisibility`). Menu-item tokens have no effect on it. |
| Home card of a menu item (`MenuItemSummaryResource`) | The menu-item token, whatever the item opens. For a centre, the same checks as for running it (`CriteriaResource.authoriseCriteriaEntity`), including criteria for properties guarded by `@Authorise`. Summaries of columns that the user may not read are left out. A denial is not an error, but reason `ACCESS_DENIED` for the card to have no values. |
| Menu settings of a user (`MenuOrderSaveAction`, `MenuGroupCollapseAction`, `MenuFavouriteAction`, `MenuFavouritesOrderAction`, `MenuNavigationAction`) | Every user may change their own settings, so the actions have no tokens of their own, and take the user from the session. Entries can be ordered, groups collapsed and items added to favourites only if they are accessible to the user. Favourites can be removed regardless. The persistent entities with the settings have no masters, and are not available through the Web API (`@DenyIntrospection`). |

`TokenUtils.authoriseCentreReading` is applied in two places: `CriteriaResource.authoriseCriteriaEntity` reports a denial together with the criteria entity, which the client needs to update the centre, and `EntityQueryCriteriaUtils.createCompletedQuery` guards every query of a centre, whichever way it is executed.

`AccessibleMenuProvider` obtains the granted tokens of all menu items at once with `IAuthorisationModel.authorised(tokens)`.
An authorisation model that accesses external information should override this method, so that it does not do so per token.

### Adopting it in an application

1. Declare module tokens with `.securityToken(...)` on the modules, and on those groups that have a module token of their own.
2. Grant the menu-item tokens to roles in a release script, e.g. from the menu items that were visible to the users of each role.
   A menu-item token lets a role run the centre, so grant it only where the role may read the entity.
   Without grants, the menus of all users are empty, including the Security Matrix.
3. Create the tables for the menu settings of users with script `20261213-#2915-mssql.sql` or `20261213-#2915-postgre.sql` of `platform-db-evolution`.
4. Regenerate the vulcanised web resources, as they contain the type information of the menu and of the actions that save its settings.
   With outdated resources, the main menu does not load in the `deployment` workflow.
5. Once the release is accepted and the grants of step 2 no longer need it, drop table `WEBMENUITEMINVISIBILITY_`, which held menu item invisibility per user in the earlier versions of TG, with script `20261221-#2915-stage2-mssql.sql` or `20261221-#2915-stage2-postgre.sql` of `platform-db-evolution`.
   The script refuses to drop the table while no role has an active grant of a menu-item token.

## Security Matrix

`SecurityMatrixInsertionPointDao` provides the matrix with the tree of tokens, the roles, and the active associations between them.
An application may rearrange the tree with `ISecurityTokenNodeTransformation`.

| What the matrix receives | Where |
|---|---|
| Template of a token | `SecurityTokenNode.getTemplate()`, sent as the name of the template in `SecurityTokenTreeNodeEntity.template`, which is empty for a token without one. It follows from the token class, so a transformation does not affect it. |
| Labels and descriptions of templates | `SecurityMatrixInsertionPoint.tokenTemplates`, from `Template.label()` and `Template.forDesc()`, in the order of their declaration |

### What is shown

The toolbar has a token filter, a role filter and toggles for templates: *All*, one for each template that the application has tokens of, and *Special* for tokens for a specific purpose, whose class names match no template.
A toggle shows the number of its tokens.
Module tokens have no template and only group other tokens, so no toggle counts them, and they are shown only as context.
A module token without tokens under it is the exception: it counts as *Special*.
Several templates can be selected together, and *All* clears the selection.

- A token is shown if its template is selected, and either its title or the title of a token above it matches the token filter.
- The tokens above a shown token are shown as context.
  Hence, a module token is shown only if there are tokens of the selected templates under it, even if its title matches the token filter.
- While a template is selected or the token filter has a text, the title of a token that has others under it is followed by the number of those shown, at all levels, which are the ones that ticking it affects.
- Typing in the token filter expands the tree, while selecting templates leaves it as it is.
- *Reload* clears the filters and the selection of templates.

### Filter syntax

Both filters match titles, ignoring case:

- Commas separate alternatives, with spaces around them ignored, and a title matches when any alternative does.
- `*` and `%` stand for any characters.
- An alternative with a wildcard matches the whole title, e.g. `*Can Access`, `Main Menu: Work Orders*`, `Work Order*Can Save`; one without matches anywhere in the title.
- Every other character matches itself.

`filterRegExp` in `tg-highlighter.js` converts the text of a filter to a regular expression, which both selects the tokens and highlights the matched parts of their titles.
The matched parts have the background of matches in other searches, `SEARCH_MATCH_BACKGROUND` of the same file, assigned to each part, as the titles are in the shadow root of the tree table.
Other searches have a syntax of their own: the palette, see *Navigation* in `web-ui/reference.md`, and the editors and tree lists, where only `%` stands for any characters, see `searchRegExp` in the same file.

### Ticking

A check box affects only what is shown: the tokens under a parent token that satisfy the filters, and the roles that satisfy the role filter.
Its state reflects the same tokens and roles, so it changes with the filters.
With *Can Access · main menu* selected, ticking a module token for a role grants that role all menu items of the module and nothing else.

- The association of a token that has other tokens under it is not displayed in the matrix and cannot be changed there: its check boxes stand for the tokens under it, and are disabled while none of them is shown.
- Changes remain pending when the filters change.
  *Save* saves and *Cancel* discards all of them, including those for tokens that are no longer shown.

Client tests: `components/test/tg-security-matrix-test.html` and `editors/test/tg-highlighter.html`.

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

## Returning to a Resource After Login

`AbstractWebResourceGuard` redirects an unauthenticated `GET` to the login page (`307`) and forbids other unauthenticated requests (`403`), as well as Service Worker requests (`?checksum=true`, `?resources=true`).
The login URI carries the path and query of the request in its fragment: `/login#/continue/<target>` (`LoginResource.loginUriContinuingTo`).
All characters of the target except the unreserved ones are percent-encoded, as the login page in the SSO mode passes the fragment to the SSO resource as a query parameter value: `/sso?hash=/continue/<target>`.
Both login modes end on the application index, with the fragment carried over:
- RSO -- `login.html` reloads after a successful login, and `GET /login` with a valid session responds `303 /`;
- SSO -- the SSO resource of the application responds `303 /#<hash>`, which requires it to return the value of `hash` unchanged.

A script at the top of `index.html` then navigates to the target, provided that it resolves to the same origin, before anything else is loaded.
The application index itself is redirected to plain `/login`: its location is in the browser's fragment, which a redirect without a fragment carries over.
`WebResourceGuardTestCase` verifies the login URIs.

## Password Hashing

`UserSecret` holds the hash of a password (`password`) and its salt (`salt`), which is random and unique to each user.
`PasswordHasher` (`@Singleton`, package `cypher` of `platform-pojo-bl`) computes hashes with Argon2id as implemented by Bouncy Castle, using 64 MiB of memory, 3 passes and 4 lanes.

**Use** — `UserSecretCo.hashPasswd(passwd, salt)` hashes a password, and `UserSecretCo.verifyPasswd(passwd, secret)` verifies one.
A hash includes the parameters that it was computed with, `$argon2id$v=19$m=65536,t=3,p=4$<hash in Base64>`, and passwords are verified with the parameters of their hashes.
Therefore the parameters for new hashes can be changed without invalidating the existing ones, and passwords should be verified with `verifyPasswd` rather than by comparing hashes.
A hash whose parameters exceed `MAX_MEMORY_IN_KIB` (256 MiB) or `MAX_PASSES` (12) is not verified, like those of earlier versions, so that a hash that was altered in the database cannot take up the resources of the server.
The parameters for new hashes must be within these limits.

**Hashes of earlier versions**, which were computed with PBKDF2, are not verified.
Their users need to reset their passwords ("Forgot password?" on the login page); an attempt to log in with such a password fails, and is recorded in the log as a warning.
It counts as a failed attempt, so a user who keeps trying is locked out (see *Login Lockout and Password Reset Cooldown*), and can reset the password only after an administrator has activated the account again.
Therefore, users should be told about the reset before an upgrade from such a version.

**Response times** — `verifyPasswd` computes a hash also for a user without a password or with a hash of an earlier version, and `DefaultAuthenticationModel` does so for an unknown username, so that response times do not disclose which usernames identify accounts.

**Limits** — at most `MAX_CONCURRENT` (4) hashes are computed at the same time, which takes up to 256 MiB with the parameters for new hashes, and at most `MAX_WAITING` (40) more requests wait for their turn.
Others are refused with `PasswordHasherBusyException`, so that numerous login attempts can exhaust neither the memory of the server nor the threads that process requests.
`LoginResource` responds to a refused attempt with status `503`.
As the credentials were not checked, such an attempt is not counted as a failed one, and does not affect whether the next one is blocked.
An application-specific `IAuthenticationModel` that catches exceptions should let this one through.
A refused password reset changes nothing, and can be repeated with the same link.

**Rate of requests** — a flood of login attempts takes up all hashes that can be computed, so that legitimate attempts are refused too, although users who are logged in, or log in with SSO, can continue.
Requests to reset a password are not hashed, but each takes up a thread for `LoginInitiateResetResource.RESPONSE_TIME`.
The application does not know from which addresses requests come if there is a reverse proxy in front of it, so the reverse proxy should limit their rate by address, e.g., with HAProxy, in the section `frontend`:

```
stick-table type ipv6 size 100k expire 1m store http_req_rate(10s)

# Compare the beginning of the path, as a trailing slash is accepted too, e.g., /login/
acl password_form path_beg /login /forgotten

# Track POST requests by address, and refuse those exceeding 20 per 10s
http-request track-sc0 src if METH_POST password_form
http-request deny deny_status 429 if METH_POST password_form { sc_http_req_rate(0) gt 20 }
```

- The login and password reset resources are reached only by their paths, with an optional trailing slash, which is ensured by `ResourceFactoryUtils.rejectIfPathIsLonger`.
  Other paths with the same beginning, e.g., `/loginx` or `/login/x`, are answered with 404, although the `Component` default host routes them to these resources.
- Only `POST` requests are limited, as the login page itself is requested much more often, e.g., by redirects.
- The table has the type `ipv6`, which holds IPv4 addresses too.
- `src` is the address that connects to HAProxy.
  If there is another proxy in front of it, e.g., that of a content delivery network, the address of the client should be used instead.
- The limit, 20 requests in 10 seconds, applies to all users behind the same address, e.g., in an office.
  Refused requests count too, so an address is refused for as long as the flood from it continues.

A flood from numerous addresses, each within the limit, needs the protection of the network or hosting provider.
The login pages offer to try again after any refused request, whether or not its response is JSON.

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

**Password reset** — `PasswordResetInitiator` initiates a reset at most once per user within `PasswordResetCooldown.COOLDOWN_IN_MINUTES` (5), keyed by user ID, so the cooldown applies whether the user is identified by username or email.
Several base users may have the same email address (`UserAlmostUniqueEmailValidator`): a request with it initiates a reset for each of them, and each is sent a link of their own, in an email that states the username.
A reset link remains valid for `UserSecretCo.RESET_UUID_EXPIRATION_IN_MINUTES` (15).
Each reset sends a new link, which replaces the one sent before, including the 24-hour activation link for a new user.
The cooldown thus also ensures that another request does not replace a link for at least 5 minutes.
Only the SHA-256 hash of the reset UUID in a link is stored (`UserSecret.resetUuid`), so that whoever can read the database, or its backup, cannot use it to set a password.
The UUID has the form `<username>-<random identifier>-<expiration time>`, where characters of the username other than Latin letters, digits, `.` and `_` are replaced with `_`, so that it needs no escaping in links and pages.
The user is identified by the hash of the whole UUID, never by the username in it.
The UUID itself is available only when it is assigned: `IUser.assignPasswordResetUuid` returns `PasswordResetUuid`, which has the UUID to send (`value`) and the saved secret with its hash (`secret`).
`INewUserNotifier.notify` receives it too, so an application-specific notifier makes the link from `value`, not from `secret.getResetUuid()`.
Tests obtain the UUID sent to a new user from their notifier, as `NewUserNotifierForTesting` of `platform-dao` does.
`UserDao.save` calls the notifier within its transaction, so that a notifier can save data together with the user.
`NewUserNotifierByEmail` sends the email asynchronously once the outermost transaction has been committed: saving a user does not wait for the mail server, a failure to send the email is logged, and nothing is sent if the transaction is rolled back.
The request (`LoginInitiateResetResource`) only looks up the users (`IUser.findUsersForPasswordReset`); assigning a link and emailing it, which only an existing user has, are performed asynchronously, each reset on a virtual thread of its own with `SU` as the current user.
All requests receive the same response after the same time, `LoginInitiateResetResource.RESPONSE_TIME` (300 ms), so that neither a slow or unavailable mail server nor the lookup discloses whether an account exists.
Only a failure of the lookup itself, e.g., if the database is not available, has another response (`500`), after the same time.
If a reset fails, e.g., because the email cannot be sent, the failure is logged and the cooldown of the user ends, so that they can request another reset at once.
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

## Types of Attachments

`AttachmentUploaderDao.save` checks an uploaded file before it is stored: first its type and extension, then those of the files in it if it is an archive, and then the file as a whole with `IMalwareScanner`.
A refused file leaves nothing in the attachments location.

The type is determined by Tika from the beginning of the file and its name.
The name is taken as the file gets it when it is saved: without dots and spaces at the end, which Windows ignores, and without anything after a zero character.
It is accepted if application property `attachments.allowlist` (a comma-separated list of MIME types) has it, or, if the property is blank, unless `AttachmentUploaderCo.ATTACHMENTS_DENYLIST` has it.
The denylist includes archives, so an application that accepts them needs an allowlist.

### Extensions

It is the extension of a file that determines which program opens it, whereas its type is determined mainly from its content.
Therefore, files with the extensions in `AttachmentUploaderCo.ATTACHMENTS_EXTENSIONS_DENYLIST` are refused whatever their content is (`ERR_RESTRICTED_EXTENSION`, and `ERR_RESTRICTED_EXTENSION_IN_ARCHIVE` for a file in an archive).
These are the extensions of:

- programs, their libraries and installers (e.g., `.exe`);
- scripts (e.g., `.ps1`);
- shortcuts, settings, help and data files that can run programs, or change the settings of a computer (e.g., `.lnk`);
- disk images (e.g., `.iso`), and archives whose files are not inspected (e.g., `.rar`).

An application that needs one of them adds it to `attachments.allowlist`, with the dot and in lower case, along with the type of such files (e.g., `application/x-rar-compressed,.rar`).
Without an allowlist, all these extensions are refused.

The case of an extension does not matter, and characters that are not visible are disregarded, so that they cannot disguise it.
Only the last extension counts, so `script.ps1.txt` is accepted as a text.

### Archives

ZIP, TAR and GZIP archives, including TAR in GZIP, are inspected.
A file with the name of a ZIP archive is inspected as such even if it begins with other content (e.g., of a PDF document), because programs extract files from it nevertheless.
Archives of other types (e.g., RAR) are accepted without an inspection if the allowlist has their types and extensions.

- A file in an archive is accepted if it would be accepted by itself.
  Only its type is determined, so neither its size nor a damage to it affects the inspection.
- A file may have several names in an archive, and it depends on the program which of them the extracted file gets, so the type and the extension need to be permitted with each of them:
  - in a ZIP archive, the names in the central directory and in the local header, each of which may have a Unicode version;
  - in a TAR archive, the names in the header of the file and in the extended headers that precede it;
  - in a GZIP archive, the name of the archive without its extension, and the name that the file had when it was compressed.
- Folders and empty files have no content, and are skipped.
- Links have the content of other files, and are checked only by their extensions, and the types that their names state, if any.
- The files that macOS adds to archives are permitted, as people are not aware of them.
  They are recognised by both name and content: `.DS_Store`, and `._*` in the AppleDouble format.
  The latter accompany other files (`._report.pdf` accompanies `report.pdf`), so the extension, and the type that the rest of the name states, if any, need to be permitted.
- An archive inside of an archive is refused, even if its type is permitted, as its files are not inspected (`ERR_ARCHIVE_IN_ARCHIVE`).
  This includes a ZIP archive with the name of a document whose type is based on ZIP (e.g., `report.docx`).
- An archive that cannot be read is refused (`ERR_UNREADABLE_ARCHIVE`), and so is a ZIP archive with an encrypted file (`ERR_ENCRYPTED_ZIP`).
- An archive with data that only some programs take for files is refused (`ERR_INCONSISTENT_ARCHIVE`):
  - A ZIP archive describes its files in the central directory at its end, and in the local header of each file.
    Some programs extract files by the former, and others (e.g., `ditto` of macOS) by the latter, so both have to describe the same files, with the same sizes and compression methods.
    `ZipLocalHeaders` compares them.
    Other data before, between and after the files is permitted.
  - In a TAR archive, entries that cannot have content, such as links, have to state no size.
    Most programs ignore the size, and take the content for the files that follow.
- An archive that would take too much time or memory to inspect is refused, as a small archive can have a very large content:
  - It can have at most 10,000 files and folders (`ERR_TOO_MANY_FILES_IN_ARCHIVE`).
  - The inspection of an archive can take at most 30 seconds (`ERR_INSPECTION_TIME_IS_OVER`), which `InspectionTime` ensures.
    The inspection of 10,000 files takes a few seconds.
    What can take much longer are files that look like documents of a type that is based on ZIP, as Tika extracts them to recognise their type.
  - In a TAR archive, `TarHeadersInputStream` limits what is kept in memory (`ERR_UNREADABLE_ARCHIVE`).
    The headers of a file can take at most 1 MB together, there can be one extended header of each kind for a file, and one global header for the whole archive.
    Sparse files, which `tar -S` creates, are not supported if their headers are continued, i.e., if they have many regions with data; those in the PAX format are.

`AttachmentArchiveInspectionTest`, `InspectionTimeTest` and `ZipLocalHeadersTest` cover these rules, with archives that they create.

## Replacement of Sessions

A request whose authenticator is not in the session cache makes `UserSessionDao.currentSession` save a new session (`UserSession`) that replaces the presented one, and the response carries the new authenticator in the authenticating cookie.
This applies to password sessions and SSO sessions alike, and to all requests that `AbstractWebResourceGuard` authenticates, whatever their addresses are.
Requests for server-sent events are not among them: `SseServlet` serves them on a port of its own.

The browser receives the new authenticator only with the response, which may take many minutes for a long-running request, or be lost.
Until then, all its tabs make requests with the previous authenticator.
Therefore, a replaced session goes through these stages:

1. **Replaced**: it remains valid until it expires, as any other session.
   If it is about to expire, it is prolonged, so that it is valid for at least the duration of sessions of untrusted devices (`prolongSession`).
2. **Retired**: a request with the authenticator of its successor tells that the browser has received that authenticator (`retireSession`).
   If the successor is still in the session cache, the request counts only once the successor is a minute old (`MIN_AGE_OF_USED_SESSION_SECS`).
   Browsers save cookies to disk with a delay, which is up to 30 seconds for those based on Chromium, so one that crashes soon after it has received a new authenticator returns with the previous one.
   From then on, the replaced session is valid for no longer than the duration of sessions of untrusted devices, which is for requests that were made earlier, and nothing prolongs it.
   Such requests are processed, but their session is not replaced again, so they receive no new authenticator, and an SSO session is not refreshed for them.
3. **Expired after it was retired**: its authenticator is treated as stolen (see *Stolen authenticators* below).

Hence, while a user continues to work, only the last two authenticators and those retired within the last few minutes are accepted.
If the user stops, the last two are accepted for as long as their sessions last.

A session knows what it replaced from its authenticator: the series ID of a session that replaced another one ends with the ID of that session (`Authenticator.replacedSessionId`), which is covered by the hash code of the authenticator.

**Generations.**
Requests that are made with the same authenticator may each save a session to replace the same one, e.g., if they are processed at the same time or by different nodes.
These sessions form a *generation*.
The browser keeps only one authenticator at a time, but may use several sessions of a generation one after another, as each response with a new authenticator replaces the one that the browser has.
Once it has used a session of the next generation, it does not return to this one.
Therefore, a generation is retired as a whole:

- The first session of a generation to be used represents it: the version of the replaced session becomes the ID of its representative (`retireSession`), and is 0 until then.
- Whichever session of the generation is presented, the one that replaces it carries the ID of the representative.
- Hence, the first use of any session of the next generation retires the representative, and `currentSession` checks the representative of the presented session (`representativeOf`) rather than that session alone.

`IUserSession.clearSession`, which logout uses, also removes the session that was replaced with the one being cleared, and its representative.
An SSO session is ended by its identifier (`clearAllWithSid`), which removes all generations.

### Stolen authenticators

A browser that has used an authenticator of a later generation does not return to an earlier one.
Therefore, if an authenticator is presented after its generation was retired and has expired, two parties have had that authenticator, or the one that it replaced.
The server cannot tell which of them makes the request:

- the adversary, if the user has continued to work since the authenticator was stolen;
- the user, if the adversary has moved on first.

If both work at the same time, each has a session of the same generation at first, and both continue only for as long as each receives the next authenticator before the other has used it.
Whoever misses this falls behind by a generation: their requests are processed for a few more minutes, but receive no new authenticator, and theft is recognised at the first request after that.
This usually takes less than an hour.
It may take longer if both make requests all the time, but a break of either of them for some 10 minutes, while the other continues, is sufficient.

Hence, `UserSessionDao.currentSession` rejects the request, removes all sessions of the user on all devices, and logs a warning, "A stolen authenticator is suspected", with a log reference to the authenticator.
The warning of `AbstractWebResourceGuard` that follows has the address and the URI of the request.
The user can log in again, whereas the adversary cannot.
Any later use of the authenticators that were issued before is only rejected.

The database may abort the removal, e.g., to resolve a deadlock with another request of the same user.
Therefore, the removal is attempted up to five times, with short delays, each time in a transaction of its own.
This applies to all removals upon a suspected theft, including those for authenticators that were tampered with, or belong to another user.
If all attempts fail, the request is rejected all the same, and an error is logged, "Could not remove sessions upon a suspected theft of an authenticator".
The sessions may still be in use then, so an administrator should end them by deactivating the user.

This is the approach of refresh token rotation in OAuth 2.0 ([RFC 9700, section 4.14.2](https://www.rfc-editor.org/rfc/rfc9700#section-4.14.2)).

**Records of retired sessions.**
Theft can be recognised only while the record of the retired session exists.
Therefore, `clearExpired`, which every login and logout calls, retains such records until the sessions that replaced them have expired too, i.e., for the duration of a session since their own expiry.

**Server clock.**
The order of sessions is known from their IDs, and the session cache measures time with a monotonic clock, which is the default of Guava, so neither depends on the clock of the server.
The expiry times of sessions do, so correcting the clock affects them:

- If it is moved forward, sessions expire earlier by as much, once they are no longer cached.
  This is noticeable for untrusted devices, whose sessions last for a few minutes: the user of a password session may have to log in again, whereas an SSO session is refreshed.
- If it is moved back, sessions expire later by as much, including the retired ones, so theft may be recognised later.

If an application runs on several servers, their clocks must be synchronised, so that they differ by much less than the duration of a session of an untrusted device.
Otherwise, a late request that is processed by a server whose clock is ahead looks like one with a stolen authenticator, and ends all sessions of the user.

**A missing session record** is a weak sign of theft, as sessions are also ended from other devices, e.g., by resetting the password.
It ends other sessions of the user only if argument `shouldConsiderTheftScenario` of `currentSession` is `true`.
The guard (`enforceUserSessionEvictionWhenDbSessionIsMissing`), `LoginResource` and `LogoutResource` do not request this.

**What is not recognised.**
Theft is recognised only if both parties continue.
If the user does not return with the stolen authenticator or a later one, e.g., because they have logged in again after their session had expired, the adversary keeps their access for as long as they use it regularly.
For an SSO session, this ends once the OP refuses to refresh it, or the user logs out.
Logging out of a password session ends only the sessions of that browser, whereas resetting the password ends all sessions of the user.

**What is mistaken for theft.**
The user has to log in again on all devices, once, if a browser presents an authenticator that it had long ago:

- its data was restored to an earlier state, e.g., from a backup;
- its cookies were copied, and both copies are in use: Safari on macOS copies them when a web application is added to the Dock.

The same happens if a request takes more than a few minutes to arrive while the user continues to work.
A reverse proxy must therefore pass requests on as they arrive, rather than receive long uploads in full first (nginx does the latter unless `proxy_request_buffering` is `off`).

### The authenticating cookie

`AbstractWebResourceGuard` adds the cookie to a response only if the request presented an authenticator that was replaced.
Once the request has been processed, the guard removes the cookie if its authenticator is no longer current (`IUserSession.isCurrent`): the browser has used a later one, has logged out, or the session has expired.
Otherwise, a late response would take the browser back to a session that is about to end or has ended.
`LoginResource`, which redirects a browser with a valid cookie to the application, follows the same rule.
Any other code that sends the cookie for an existing session must do so too, or the user is mistaken for an adversary a few minutes later.
Not sending a cookie is always safe, as the browser continues with the authenticator that it has.
All guarded responses carry `Cache-Control: private`, so that shared caches, which tend to store responses without cookies, do not store them.

**Untrusted devices.**
The cookie expires in the browser together with its session.
As sessions of untrusted devices are short, a request that is processed for longer than what remains of the session leaves the browser without a cookie, unless a response to another request has brought a new one.

### Tests

`UserSessionReplacementTestCase` and `WebResourceGuardOverlappingRequestsTestCase` test the replacement of sessions, stolen authenticators and false alarms, including for browsers on two devices, with requests that overlap at random and arrive late, and responses that are lost.
`UserSessionRemovalUponSuspectedTheftTestCase` tests that the removal of sessions is repeated if it is aborted.
`LoginResourceExistingSessionTest` tests the login page for browsers that already have a cookie.

## SSO Session Contract

`ISsoSessionController` is the contract by which an application, or a library for it, integrates Single Sign-On (SSO) with an OpenID Connect Provider (OP) into the life cycle of application sessions (`UserSession`).
The platform calls it; the default implementation does nothing.
An SSO session is what an implementation keeps for a session identifier, tokens in particular.
The Javadoc of the interface is the full statement of the contract; this section summarises it.

### Session identifiers

An application session that was started by SSO has a session identifier (`UserSession.sid`), which the implementation supplies to `IUserSession.newSession(user, isDeviceTrusted, sid)`.
A session without one (`sid` is `null`) is a password session: the platform does not call the controller for it, and rejects it once it has expired.
An SSO session that has expired is still regenerated, but only after its refresh has been successful, and only if it was not retired (see *Stolen authenticators*).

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
| `refresh(sid)` | An application session with `sid` is regenerated: a request whose authenticator is not in the session cache (`UserSessionDao.currentSession`), unless the session was retired | `sid` is never `null` |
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
  One that has not expired is regenerated first, so that requests made at the same time find the regenerated session in the cache: by the time of the refresh the regenerated session has been saved, and the previous one has been prolonged if it was about to expire.
  One that has expired is not valid unless the OP confirms the SSO session, so it is refreshed first, and regenerated only if the result is successful.
  Requests made at the same time with the same authenticator each wait for their own refresh; a request that finds the session regenerated by another one in the meantime (in the cache) proceeds with it, instead of regenerating the session once more.
  After an exception or a `null` result, nothing is changed (no session is saved or cached, and the session remains expired), and the requests that follow are denied as well, until a refresh is successful.
- A session that is removed while it is being regenerated (e.g., by a logout, or together with all sessions of its user) does not come back.
  The refresh of an expired session may take a while, and its regeneration follows the refresh, so the removal is detected after the regeneration (the session presented no longer exists): the regenerated session is removed, and the request is denied.
  If the session is removed within the milliseconds that the regeneration itself takes, the record of the regenerated session may remain until it expires.
  The browser does not receive its authenticator, as it is not current without the session that it replaced (`IUserSession.isCurrent`).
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
