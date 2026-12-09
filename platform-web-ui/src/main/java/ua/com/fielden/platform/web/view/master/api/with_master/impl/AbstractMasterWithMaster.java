package ua.com.fielden.platform.web.view.master.api.with_master.impl;

import org.apache.commons.lang3.StringUtils;
import ua.com.fielden.platform.basic.IValueMatcherWithContext;
import ua.com.fielden.platform.dom.DomElement;
import ua.com.fielden.platform.dom.InnerTextElement;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.utils.ResourceLoader;
import ua.com.fielden.platform.web.centre.api.actions.EntityActionConfig;
import ua.com.fielden.platform.web.centre.api.resultset.impl.FunctionalActionKind;
import ua.com.fielden.platform.web.interfaces.IRenderable;
import ua.com.fielden.platform.web.view.master.api.IMaster;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static ua.com.fielden.platform.web.centre.EntityCentre.IMPORTS;
import static ua.com.fielden.platform.web.view.master.EntityMaster.ENTITY_TYPE;
import static ua.com.fielden.platform.web.view.master.EntityMaster.flattenedNameOf;

public abstract class AbstractMasterWithMaster<T extends AbstractEntity<?>> implements IMaster<T> {

    private final IRenderable renderable;

    public AbstractMasterWithMaster(final Class<T> entityType, final Class<? extends AbstractEntity<?>> embededMasterType, final boolean shouldRefreshParentCentreAfterSave) {
        final String entityMasterStr = ResourceLoader.getText("ua/com/fielden/platform/web/master/tg-entity-master-template.js")
                .replace(IMPORTS, "import '/resources/element_loader/tg-element-loader.js';\n" + StringUtils.join(getAdditionalImports(), "\n"))
                .replace(ENTITY_TYPE, flattenedNameOf(entityType))
                .replace("<!--@tg-entity-master-content-->",
                          "<tg-element-loader id='loader' context='[[_createContextHolderForEmbeddedViews]]' context-property='getMasterEntity' "
                        + "    import=" + getImportUri(embededMasterType)
                        + "    element-name=" + getElementName(embededMasterType)
                        + "    attrs='[[_calcAttrs(_currBindingEntity, menuItemTitle)]]'"
                        + "    >"
                        + "</tg-element-loader>")
                // `_calcAttrs` is defined before `ready`, as the bound `attrs` are first calculated during `ready` of Polymer:
                //   `menuItemTitle` is assigned to this master before it is attached (see `attrs` of `tg-element-loader` and `_getElement` of `tg-custom-action-dialog`).
                // There are no attributes until an entity is bound: `_currBindingEntity` is `undefined` before the first one, and `null` after `_resetState`.
                .replace("//@created-callback",
                        "this._calcAttrs = (function(_currBindingEntity, menuItemTitle){\n" +
                        "   if (_currBindingEntity) {\n" +
                        "       const attrs = " + getAttributes(embededMasterType, "_currBindingEntity", shouldRefreshParentCentreAfterSave) + "\n" +
                        "       attrs.menuItemTitle = menuItemTitle;\n" +
                        "       return attrs;\n" +
                        "   };\n" +
                        "}).bind(this);\n")
                .replace("//@ready-callback",
                        "this.masterWithMaster = true;\n" +
                        "this._focusEmbededView = function () {\n" +
                        "    if (this.wasLoaded() && this.$.loader.loadedElement.focusView) {\n" +
                        "        this.$.loader.loadedElement.focusView();\n" +
                        "    }\n" +
                        "}.bind(this);\n" +
                        "this._hasEmbededView = function () {\n" +
                        "    return true;\n" +
                        "}.bind(this);\n" +
                        "self.wasLoaded = function () {\n" +
                        "    if (this.$.loader.loadedElement && this.$.loader.loadedElement.wasLoaded) {\n" +
                        "        return this.$.loader.loadedElement.wasLoaded();\n" +
                        "    }\n" +
                        "    return false;\n" +
                        "}.bind(self);\n" +
                        "this._focusNextEmbededView = function (e) {\n" +
                        "    if (this.wasLoaded() && this.$.loader.loadedElement.focusNextView) {\n" +
                        "        this.$.loader.loadedElement.focusNextView(e);\n" +
                        "    }\n" +
                        "}.bind(this);\n" +
                        "this._focusPreviousEmbededView = function (e) {\n" +
                        "    if (this.wasLoaded() && this.$.loader.loadedElement.focusPreviousView) {\n" +
                        "        this.$.loader.loadedElement.focusPreviousView(e);\n" +
                        "    }\n" +
                        "}.bind(this);\n" +
                        getAdditionalReadyCallbackCode())
                .replace("//@attached-callback",
                          "this.canLeave = async function (leaveReason) {"
                        + "    const embeddedMaster = this.$.loader.loadedElement;\n"
                        + "    if (embeddedMaster && embeddedMaster.classList.contains('canLeave')) {\n"
                        + "        await embeddedMaster.canLeave(leaveReason);\n"
                        + "    }\n"
                        + "    if (this._reflector().findTypeByName(this.entityType).isCustomisableCanLeave()) {\n"
                        + "        return this.customCanLeave(leaveReason);\n"
                        + "    }\n"
                        + "    return true;\n"
                        + "}.bind(this);\n"
                        + "this.addEventListener('after-load', " + getAfterLoadListener() + ");\n")
                .replace("@prefDim", "null")
                .replace("@noUiValue", "false")
                .replace("@saveOnActivationValue", "true");

        renderable = new IRenderable() {
            @Override
            public DomElement render() {
                return new InnerTextElement(entityMasterStr);
            }
        };
    }

    protected List<String> getAdditionalImports() {
        return new ArrayList<>();
    };

    /**
     * Returns additional JS code to be appended to the `ready` callback of this master.
     * Both `this` and `self` refer to the master element at that point.
     *
     * This method is invoked from the constructor.
     * Overriding implementations must return a constant, and must not depend on subclass state.
     */
    protected String getAdditionalReadyCallbackCode() {
        return "";
    }

    /**
     * Returns the implementation for the after load listener of embedded master.
     *
     * @return
     */
    protected String getAfterLoadListener() {
        return "this._assignPostSavedHandlersForEmbeddedMaster.bind(this)";
    }

    /// Returns JS code of an object literal with the attributes of the embedded master.
    ///
    /// The title of this master (`menuItemTitle`) is added to these attributes, so that the embedded master gets it.
    /// The attributes are recalculated when the title changes, so that an embedded master that is loaded afterwards gets the changed title
    /// (e.g., when a dynamic action changes the title of the dialog because the type of the embedded master changes, see `tg-custom-action-dialog._handleMasterBeforeChange`).
    ///
    protected abstract String getAttributes(final Class<? extends AbstractEntity<?>> entityType, String bindingEntityName, final boolean shouldRefreshParentCentreAfterSave);

    protected abstract String getElementName(final Class<? extends AbstractEntity<?>> entityType);

    protected abstract String getImportUri(final Class<? extends AbstractEntity<?>> entityType);

    @Override
    public Optional<Class<? extends IValueMatcherWithContext<T, ?>>> matcherTypeFor(final String propName) {
        return Optional.empty();
    }

    @Override
    public IRenderable render() {
        return renderable;
    }

    @Override
    public EntityActionConfig actionConfig(final FunctionalActionKind actionKind, final int actionNumber) {
        throw new UnsupportedOperationException("Getting of action configuration is not supported.");
    }
}
