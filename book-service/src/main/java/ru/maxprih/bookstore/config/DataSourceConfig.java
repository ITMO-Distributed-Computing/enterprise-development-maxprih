package ru.maxprih.bookstore.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.datasource.LazyConnectionDataSourceProxy;

import javax.sql.DataSource;
import java.util.Map;

@Configuration
public class DataSourceConfig {

    @Bean
    @ConfigurationProperties("spring.datasource.primary")
    public DataSourceProperties primaryDataSourceProperties() {
        return new DataSourceProperties();
    }

    @Bean
    @ConfigurationProperties("spring.datasource.replica")
    public DataSourceProperties replicaDataSourceProperties() {
        return new DataSourceProperties();
    }

    @Bean
    @Primary
    public DataSource dataSource(
            @Qualifier("primaryDataSourceProperties") DataSourceProperties primaryProperties,
            @Qualifier("replicaDataSourceProperties") DataSourceProperties replicaProperties) {
        HikariDataSource primary = pool(primaryProperties, ReplicaRoutingDataSource.PRIMARY);
        HikariDataSource replica = pool(replicaProperties, ReplicaRoutingDataSource.REPLICA);

        ReplicaRoutingDataSource routing = new ReplicaRoutingDataSource();
        routing.setDefaultTargetDataSource(primary);
        routing.setTargetDataSources(Map.of(
                ReplicaRoutingDataSource.PRIMARY, primary,
                ReplicaRoutingDataSource.REPLICA, replica));
        routing.afterPropertiesSet();
        return new LazyConnectionDataSourceProxy(routing);
    }

    private static HikariDataSource pool(DataSourceProperties properties, String poolName) {
        HikariDataSource dataSource = properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
        dataSource.setPoolName(poolName);
        dataSource.setMaximumPoolSize(10);
        dataSource.setMinimumIdle(1);
        dataSource.setConnectionTimeout(3000);
        dataSource.setValidationTimeout(1000);
        if (ReplicaRoutingDataSource.REPLICA.equals(poolName)) {
            dataSource.setInitializationFailTimeout(-1);
        }
        return dataSource;
    }
}
