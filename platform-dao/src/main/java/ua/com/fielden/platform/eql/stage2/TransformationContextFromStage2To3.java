package ua.com.fielden.platform.eql.stage2;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.query.DbVersion;
import ua.com.fielden.platform.eql.exceptions.EqlStage2ProcessingException;
import ua.com.fielden.platform.eql.meta.EqlTable;
import ua.com.fielden.platform.eql.meta.EqlTables;
import ua.com.fielden.platform.eql.stage0.QueryModelToStage1Transformer;
import ua.com.fielden.platform.eql.stage3.Operations;
import ua.com.fielden.platform.eql.stage3.sources.ISource3;
import ua.com.fielden.platform.meta.IDomainMetadata;
import ua.com.fielden.platform.types.tuples.T2;

import java.util.HashMap;
import java.util.Map;

import static java.util.Collections.emptyMap;
import static java.util.Collections.unmodifiableMap;
import static ua.com.fielden.platform.types.tuples.T2.t2;

public class TransformationContextFromStage2To3 {

    private final IPropPathResolver.Result propPathResolverResult;
    private final QueryModelToStage1Transformer gen;
    private final EqlTables eqlTables;
    private final DbVersion dbVersion;
    private final IDomainMetadata domainMetadata;
    private final Operations operations;
    private final Map<Integer, ISource3> sourcesByIds = new HashMap<>();
    private final Map<String, Object> sqlParamValuesByNames = new HashMap<>();
    private final Map<Object, String> sqlParamNamesByValues = new HashMap<>();
    public final int sqlId;
    private final int paramId; //incremented after each new param name generation

    public TransformationContextFromStage2To3(
            final IPropPathResolver.Result propPathResolverResult,
            final QueryModelToStage1Transformer gen,
            final EqlTables eqlTables,
            final DbVersion dbVersion,
            final IDomainMetadata domainMetadata,
            final Operations operations)
    {
        this(propPathResolverResult, gen, eqlTables, dbVersion, domainMetadata, operations, emptyMap(), emptyMap(), emptyMap(), 0, 1);
    }

    private TransformationContextFromStage2To3(
            final IPropPathResolver.Result propPathResolverResult,
            final QueryModelToStage1Transformer gen,
            final EqlTables eqlTables,
            final DbVersion dbVersion,
            final IDomainMetadata domainMetadata,
            final Operations operations,
            final Map<Integer, ISource3> sourcesByIds,
            final Map<String, Object> sqlParamValuesByNames,
            final Map<Object, String> sqlParamNamesByValues,
            final int sqlId,
            final int paramId)
    {
        this.propPathResolverResult = propPathResolverResult;
        this.gen = gen;
        this.eqlTables = eqlTables;
        this.dbVersion = dbVersion;
        this.domainMetadata = domainMetadata;
        this.operations = operations;
        this.sourcesByIds.putAll(sourcesByIds);
        this.sqlParamValuesByNames.putAll(sqlParamValuesByNames);
        this.sqlParamNamesByValues.putAll(sqlParamNamesByValues);
        this.sqlId = sqlId;
        this.paramId = paramId;
    }

    public IPropPathResolver.Result propResolutions() {
        return propPathResolverResult;
    }

    public DbVersion dbVersion() {
        return dbVersion;
    }

    public IDomainMetadata domainMetadata() {
        return domainMetadata;
    }

    public Operations operations() {
        return operations;
    }

    public QueryModelToStage1Transformer gen() {
        return gen;
    }

    public EqlTable getTable(final Class<? extends AbstractEntity<?>> sourceType) {
        return eqlTables.getTableForEntityTypeOrThrow(sourceType);
    }

    public Map<String, Object> getSqlParamValues() {
        return unmodifiableMap(sqlParamValuesByNames);
    }
    
    public T2<String, TransformationContextFromStage2To3> obtainParamNameAndUpdateContext(final Object paramValue) {
        final String existingParamName = sqlParamNamesByValues.get(paramValue);
        if (existingParamName != null) {
            return t2(existingParamName, this);
        } else {
            final String paramName = "P_" + paramId;
            final TransformationContextFromStage2To3 result = new TransformationContextFromStage2To3(
                    propPathResolverResult,
                    gen,
                    eqlTables,
                    dbVersion,
                    domainMetadata,
                    operations,
                    sourcesByIds,
                    sqlParamValuesByNames,
                    sqlParamNamesByValues,
                    sqlId,
                    paramId + 1);
            result.sqlParamValuesByNames.put(paramName, paramValue);
            result.sqlParamNamesByValues.put(paramValue, paramName);

            return t2(paramName, result);
        }
    }

    public TransformationContextFromStage2To3 cloneWithNextSqlId() {
        return new TransformationContextFromStage2To3(
                propPathResolverResult,
                gen,
                eqlTables,
                dbVersion,
                domainMetadata,
                operations,
                sourcesByIds,
                sqlParamValuesByNames,
                sqlParamNamesByValues,
                sqlId + 1,
                paramId);
    }

    public TransformationContextFromStage2To3 cloneWithSource(final ISource3 source) {
        final TransformationContextFromStage2To3 result = new TransformationContextFromStage2To3(
                propPathResolverResult,
                gen,
                eqlTables,
                dbVersion,
                domainMetadata,
                operations,
                sourcesByIds,
                sqlParamValuesByNames,
                sqlParamNamesByValues,
                sqlId,
                paramId);
        result.sourcesByIds.put(source.id(), source);
        return result;
    }

    public ISource3 getSource(final Integer sourceId) {
        final var source = sourcesByIds.get(sourceId);
        if (source == null) {
            throw new EqlStage2ProcessingException("Missing source with ID [%s].".formatted(sourceId));
        }
        return source;
    }

}
