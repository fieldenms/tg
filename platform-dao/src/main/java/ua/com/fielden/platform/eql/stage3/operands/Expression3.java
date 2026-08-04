package ua.com.fielden.platform.eql.stage3.operands;

import ua.com.fielden.platform.entity.query.DbVersion;
import ua.com.fielden.platform.eql.meta.PropType;
import ua.com.fielden.platform.eql.stage2.TransformationResultFromStage2To3;
import ua.com.fielden.platform.meta.IDomainMetadata;
import ua.com.fielden.platform.utils.ToString;

import java.util.List;

import static java.util.stream.Collectors.joining;

public class Expression3 extends AbstractSingleOperand3 {

    public final ISingleOperand3 firstOperand;
    public final List<CompoundSingleOperand3> otherOperands;

    public Expression3(final ISingleOperand3 first, final List<CompoundSingleOperand3> items, final PropType type) {
        super(type);
        this.firstOperand = first;
        this.otherOperands = items;
    }

    public static TransformationResultFromStage2To3<? extends ISingleOperand3> simplify(final TransformationResultFromStage2To3<Expression3> exprTr) {
        return exprTr.item.isSingleOperandExpression()
                ? new TransformationResultFromStage2To3<>(exprTr.item.firstOperand, exprTr.updatedContext)
                : exprTr;
    }

    public Expression3 update(final ISingleOperand3 first, final List<CompoundSingleOperand3> items) {
        if (first == this.firstOperand && items == this.otherOperands) {
            return this;
        }
        else {
            return new Expression3(first, items, type);
        }
    }

    public boolean isSingleOperandExpression() {
        return otherOperands.isEmpty();
    }

    @Override
    public String sql(final IDomainMetadata metadata, final DbVersion dbVersion) {
        return isSingleOperandExpression()
                ? firstOperand.sql(metadata, dbVersion)
                : "("
                  + firstOperand.sql(metadata, dbVersion)
                  + otherOperands.stream().map(co -> co.sql(metadata, dbVersion)).collect(joining())
                  + ")";
    }

    @Override
    protected ToString addToString(final ToString toString) {
        return super.addToString(toString)
                .add("first", firstOperand)
                .add("rest", otherOperands);
    }

}
