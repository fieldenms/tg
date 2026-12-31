package ua.com.fielden.platform.menu;

import com.google.inject.Inject;
import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;

import static ua.com.fielden.platform.error.Result.failuref;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;
import static ua.com.fielden.platform.security.tokens.TokenUtils.*;

/// A DAO for entity [MenuFavouriteAction].
///
@EntityType(MenuFavouriteAction.class)
public class MenuFavouriteActionDao extends CommonEntityDao<MenuFavouriteAction> implements MenuFavouriteActionCo {

    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;

    @Inject
    protected MenuFavouriteActionDao(final IAuthorisationModel authorisationModel, final ISecurityTokenProvider securityTokenProvider) {
        this.authorisationModel = authorisationModel;
        this.securityTokenProvider = securityTokenProvider;
    }

    @Override
    @SessionRequired
    public MenuFavouriteAction save(final MenuFavouriteAction action) {
        action.isValid().ifFailure(Result::throwRuntime);

        final UserFavouriteMenuItemCo co$Favourite = co$(UserFavouriteMenuItem.class);
        if (action.isFavourite()) {
            findToken(action.getMenuItem(), MAIN_MENU_ITEM_ACCESS, securityTokenProvider)
                    .map(authorisationModel::authorise)
                    .orElseGet(() -> failuref(ERR_TOKEN_NOT_FOUND, MAIN_MENU_ITEM_ACCESS, action.getMenuItem()))
                    .ifFailure(Result::throwRuntime);
            co$Favourite.addFavourite(getUser(), action.getMenuItem());
        } else {
            co$Favourite.removeFavourite(getUser(), action.getMenuItem());
        }
        return super.save(action);
    }

}
