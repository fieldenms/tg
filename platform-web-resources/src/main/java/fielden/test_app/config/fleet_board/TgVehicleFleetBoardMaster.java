package fielden.test_app.config.fleet_board;

import static ua.com.fielden.platform.utils.CollectionUtil.linkedSetOf;
import static ua.com.fielden.platform.web.centre.EntityCentre.IMPORTS;
import static ua.com.fielden.platform.web.view.master.EntityMaster.ENTITY_TYPE;
import static ua.com.fielden.platform.web.view.master.EntityMaster.flattenedNameOf;
import static ua.com.fielden.platform.web.view.master.api.impl.SimpleMasterBuilder.createImports;

import java.util.Optional;

import fielden.test_app.fleet_board.TgVehicleFleetBoard;
import ua.com.fielden.platform.basic.IValueMatcherWithContext;
import ua.com.fielden.platform.dom.DomElement;
import ua.com.fielden.platform.dom.InnerTextElement;
import ua.com.fielden.platform.utils.ResourceLoader;
import ua.com.fielden.platform.web.centre.api.actions.EntityActionConfig;
import ua.com.fielden.platform.web.centre.api.resultset.impl.FunctionalActionKind;
import ua.com.fielden.platform.web.interfaces.IRenderable;
import ua.com.fielden.platform.web.view.master.api.IMaster;

/// The master of [TgVehicleFleetBoard], the alternative view of the Vehicle Fleet Board centre.
/// It renders `tg-vehicle-fleet-board` with the data that the centre passes to its insertion points.
/// The map master does the same for `tg-map`.
///
public class TgVehicleFleetBoardMaster implements IMaster<TgVehicleFleetBoard> {

    private final IRenderable renderable;

    public TgVehicleFleetBoardMaster() {
        final DomElement board = new DomElement("tg-vehicle-fleet-board")
                .clazz("tg-vehicle-fleet-board")
                .attr("entity", "[[_currBindingEntity]]")
                .attr("column-properties-mapper", "{{columnPropertiesMapper}}")
                .attr("centre-selection", "[[centreSelection]]")
                .attr("custom-event-target", "[[customEventTarget]]")
                .attr("retrieved-entities", "{{retrievedEntities}}");

        final String prefDim = "{'width': function() {return '100%'}, 'height': function() {return '100%'}, "
                + "'widthUnit': '', 'heightUnit': ''}";
        final String entityMasterStr = ResourceLoader.getText("ua/com/fielden/platform/web/master/tg-entity-master-template.js")
                .replace(IMPORTS, createImports(linkedSetOf("sample/tg-vehicle-fleet-board")))
                .replace(ENTITY_TYPE, flattenedNameOf(TgVehicleFleetBoard.class))
                .replace("<!--@tg-entity-master-content-->", board.toString())
                .replace("//generatedPrimaryActions", "")
                .replace("//@attached-callback", "self.classList.remove('canLeave');\n")
                .replace("@prefDim", prefDim)
                .replace("@noUiValue", "false")
                .replace("@saveOnActivationValue", "true");

        renderable = () -> new InnerTextElement(entityMasterStr);
    }

    @Override
    public IRenderable render() {
        return renderable;
    }

    @Override
    public Optional<Class<? extends IValueMatcherWithContext<TgVehicleFleetBoard, ?>>> matcherTypeFor(final String propName) {
        return Optional.empty();
    }

    @Override
    public EntityActionConfig actionConfig(final FunctionalActionKind actionKind, final int actionNumber) {
        throw new UnsupportedOperationException("Getting of action configuration is not supported.");
    }

}
