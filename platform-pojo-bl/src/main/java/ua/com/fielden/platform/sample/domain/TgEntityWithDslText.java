package ua.com.fielden.platform.sample.domain;

import ua.com.fielden.platform.dsl.DslTextValidator;
import ua.com.fielden.platform.entity.AbstractPersistentEntity;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.entity.annotation.mutator.AfterChange;
import ua.com.fielden.platform.entity.annotation.mutator.BeforeChange;
import ua.com.fielden.platform.entity.annotation.mutator.ClassParam;
import ua.com.fielden.platform.entity.annotation.mutator.Handler;
import ua.com.fielden.platform.reflection.TitlesDescsGetter;
import ua.com.fielden.platform.sample.domain.definers.TgEntityWithDslTextLockedDefiner;
import ua.com.fielden.platform.utils.Pair;

import static ua.com.fielden.platform.entity.annotation.IsProperty.MAX_LENGTH;

/// An entity with properties that hold text in the Entity Expression Language, for the example of DSL text editors.
///
/// Names in the text are the properties of another entity type, which depends on [#forFuelUsage] of this entity or of its [#parent].
///
@KeyType(String.class)
@KeyTitle("Name")
@DescTitle("Description")
@CompanionObject(TgEntityWithDslTextCo.class)
@MapEntityTo
@EntityTitle(value = "Entity With DSL Text", desc = "An entity with text in a domain-specific language.")
public class TgEntityWithDslText extends AbstractPersistentEntity<String> {

    private static final Pair<String, String> entityTitleAndDesc = TitlesDescsGetter.getEntityTitleAndDesc(TgEntityWithDslText.class);
    public static final String ENTITY_TITLE = entityTitleAndDesc.getKey();
    public static final String ENTITY_DESC = entityTitleAndDesc.getValue();

    public static final int EXPRESSION_LENGTH = 255;

    @IsProperty(length = EXPRESSION_LENGTH)
    @MapTo
    @Title(value = "Expression", desc = "An expression that yields a value.")
    @BeforeChange(@Handler(value = DslTextValidator.class, non_ordinary = @ClassParam(name = "support", value = TgExpressionSupport.class)))
    private String expression;

    @IsProperty(length = MAX_LENGTH)
    @MapTo
    @Title(value = "Condition", desc = "An expression that yields a condition.")
    @BeforeChange(@Handler(value = DslTextValidator.class, non_ordinary = @ClassParam(name = "support", value = TgExpressionSupport.class)))
    private String condition;

    @IsProperty
    @MapTo
    @Title(value = "For fuel usage?", desc = "Determines whether the text refers to properties of a fuel usage rather than those of a vehicle.")
    @Dependent({"expression", "condition"})
    private boolean forFuelUsage;

    @IsProperty
    @MapTo
    @Title(value = "Parent", desc = "An entity that determines what the text refers to, if specified.")
    @Dependent({"expression", "condition"})
    private TgEntityWithDslText parent;

    @IsProperty
    @MapTo
    @Title(value = "Locked?", desc = "Determines whether the text is read-only.")
    @AfterChange(TgEntityWithDslTextLockedDefiner.class)
    private boolean locked;

    @Observable
    public TgEntityWithDslText setLocked(final boolean locked) {
        this.locked = locked;
        return this;
    }

    public boolean isLocked() {
        return locked;
    }

    @Observable
    public TgEntityWithDslText setParent(final TgEntityWithDslText parent) {
        this.parent = parent;
        return this;
    }

    public TgEntityWithDslText getParent() {
        return parent;
    }

    @Observable
    public TgEntityWithDslText setForFuelUsage(final boolean forFuelUsage) {
        this.forFuelUsage = forFuelUsage;
        return this;
    }

    public boolean isForFuelUsage() {
        return forFuelUsage;
    }

    @Observable
    public TgEntityWithDslText setCondition(final String condition) {
        this.condition = condition;
        return this;
    }

    public String getCondition() {
        return condition;
    }

    @Observable
    public TgEntityWithDslText setExpression(final String expression) {
        this.expression = expression;
        return this;
    }

    public String getExpression() {
        return expression;
    }

}
