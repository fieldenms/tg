package ua.com.fielden.platform.persistence;

import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.service.Service;
import org.hibernate.usertype.UserType;
import ua.com.fielden.platform.entity.factory.EntityFactory;

import java.sql.ResultSet;

/// Definitions of Hibernate services, which enable injection of dependencies that would normally be injected by Guice,
/// into types that Hibernate instantiates itself, such as [UserType] implementations.
///
/// A service can be accessed through the chain of:
/// 1. [org.hibernate.engine.spi.SharedSessionContractImplementor#getFactory]
/// 2. [org.hibernate.engine.spi.SessionFactoryImplementor#getServiceRegistry]
/// 3. [org.hibernate.service.ServiceRegistry#getService]
///
/// [org.hibernate.engine.spi.SharedSessionContractImplementor] is one of the parameters of [UserType#nullSafeGet] and [UserType#nullSafeSet].
/// Hibernate calls [UserType#nullSafeGet] when creating proxy instances upon loading persisted TG entities.
///
public final class HibernateServices {

    /// A Hibernate service that provides [EntityFactory].
    ///
    public record EntityFactoryService(EntityFactory entityFactory) implements Service {}

}
