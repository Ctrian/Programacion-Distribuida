package com.programacion.distribuida.customers;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import io.vertx.ext.consul.CheckOptions;
import io.vertx.ext.consul.ConsulClientOptions;
import io.vertx.ext.consul.ServiceOptions;
import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.ext.consul.ConsulClient;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import java.time.Duration;

@ApplicationScoped
public class CustomersLifeCycle {
    private static final Logger LOG = Logger.getLogger(CustomersLifeCycle.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    @ConfigProperty(name = "consul.host")
    String consulHost;
    @ConfigProperty(name = "consul.port")
    int consulPort;
    @ConfigProperty(name = "quarkus.application.name")
    String appName;
    @ConfigProperty(name = "customers.address")
    String address;
    @ConfigProperty(name = "quarkus.http.port")
    int port;

    private ConsulClient client;
    private String serviceId;

    void start(@Observes StartupEvent event, Vertx vertx) {
        client = ConsulClient.create(vertx, new ConsulClientOptions()
                .setHost(consulHost).setPort(consulPort));
        serviceId = "%s-%s:%d".formatted(appName, address, port);
        var check = new CheckOptions()
                .setHttp("http://%s:%d/ping".formatted(address, port))
                .setInterval("5s")
                .setDeregisterAfter("1m");
        var service = new ServiceOptions()
                .setName(appName).setId(serviceId)
                .setAddress(address).setPort(port)
                .setCheckOptions(check);

        client.registerService(service).await().atMost(TIMEOUT);
        LOG.infof("Servicio registrado en Consul: %s", serviceId);
    }

    void stop(@Observes ShutdownEvent event) {
        if (client == null) return;
        try {
            client.deregisterService(serviceId).await().atMost(TIMEOUT);
            LOG.infof("Servicio retirado de Consul: %s", serviceId);
        } catch (RuntimeException ex) {
            LOG.warnf(ex, "No se pudo retirar %s de Consul", serviceId);
        } finally {
            client.close();
        }
    }
}
