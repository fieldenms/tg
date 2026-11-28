package ua.com.fielden.platform.persistence.types;

import org.apache.logging.log4j.Logger;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.usertype.UserType;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.meta.PropertyDescriptor;
import ua.com.fielden.platform.persistence.HibernateServices.EntityFactoryService;
import ua.com.fielden.platform.types.markers.IPropertyDescriptorType;

import java.io.Serializable;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

import static org.apache.logging.log4j.LogManager.getLogger;

/**
 * Class that helps Hibernate to map {@link PropertyDescriptor} class into the database.
 *
 * @author TG Team
 */
public class PropertyDescriptorType implements UserType, IPropertyDescriptorType {

    private static final Logger LOGGER = getLogger(PropertyDescriptorType.class);
    
    public static final PropertyDescriptorType INSTANCE = new PropertyDescriptorType();
    
    private static final int[] SQL_TYPES = { Types.VARCHAR };

    @Override
    public int[] sqlTypes() {
        return SQL_TYPES;
    }

    @Override
    public Class<?> returnedClass() {
        return PropertyDescriptor.class;
    }

    /// Hibernate calls this method when it loads an entity itself (e.g., to save changes to a persisted entity), whereas EQL calls [#instantiate(Object, EntityFactory)].
    ///
    @Override
    public Object nullSafeGet(final ResultSet resultSet, final String[] names, final SharedSessionContractImplementor session, final Object owner) throws SQLException {
        final var string = resultSet.getString(names[0]);
        if (string == null) {
            return null;
        }
        final var factory = session.getFactory().getServiceRegistry().requireService(EntityFactoryService.class).entityFactory();
        return PropertyDescriptor.fromString(string, factory, false);
    }

    @Override
    public Object instantiate(final Object argument, final EntityFactory factory) {
        if (argument == null) {
            return null;
        }

        return PropertyDescriptor.fromString((String) argument, factory, true).beginInitialising();
    }

    @Override
    public void nullSafeSet(final PreparedStatement preparedStatement, final Object value, final int index, final SharedSessionContractImplementor session) throws SQLException {
        if (null == value) {
            preparedStatement.setNull(index, Types.VARCHAR);
        } else {
            preparedStatement.setString(index, value.toString());
        }
    }

    @Override
    public Object deepCopy(final Object value) {
        return value;
    }

    @Override
    public boolean isMutable() {
        return false;
    }

    @Override
    public Object assemble(final Serializable cached, final Object owner) {
        return cached;
    }

    @Override
    public Serializable disassemble(final Object value) {
        return (Serializable) value;
    }

    @Override
    public Object replace(final Object original, final Object target, final Object owner) {
        return original;
    }

    @Override
    public int hashCode(final Object x) {
        return x.hashCode();
    }

    @Override
    public boolean equals(final Object x, final Object y) {
        if (x == y) {
            return true;
        }
        if (null == x || null == y) {
            return false;
        }
        return x.equals(y);
    }
}
