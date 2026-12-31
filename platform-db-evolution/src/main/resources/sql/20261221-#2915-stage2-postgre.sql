-- Issue #2915: Navigation in the Web UI.
-- https://github.com/fieldenms/tg/issues/2915
--
-- Stage 2: drops the table of `WebMenuItemInvisibility`, which held the invisibility of menu items per user.
-- Since #2915, access to menu items is granted to roles by menu-item tokens, and the platform no longer has the entity.
-- Apply it once the release with #2915 is accepted, and once an application has migrated what it needs from the table into grants of menu-item tokens.
-- The data of the table cannot be restored by the application, so keep a copy if it may be needed later.
--
-- The script refuses to drop the table while no role has an active grant of a menu-item token, as then the menus of all users are empty, and the grants may still have to be computed from the table.
--
-- The script is idempotent.

DO $$
BEGIN
    IF to_regclass('WEBMENUITEMINVISIBILITY_') IS NOT NULL THEN
        IF NOT EXISTS (SELECT FROM SECURITYROLEASSOCIATION_ WHERE ACTIVE_ = 'Y' AND SECURITYTOKEN_ LIKE '%\_MainMenuCanAccess\_Token') THEN
            RAISE EXCEPTION 'WEBMENUITEMINVISIBILITY_ is not dropped: no role has an active grant of a menu-item token. Grant access to menu items first, as they may have to be computed from this table.';
        END IF;

        DROP TABLE WEBMENUITEMINVISIBILITY_;
    END IF;
END $$;
