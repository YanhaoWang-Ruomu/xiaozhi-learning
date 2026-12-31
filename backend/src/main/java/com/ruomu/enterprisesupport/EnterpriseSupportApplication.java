package com.ruomu.enterprisesupport;

import com.ruomu.enterprisesupport.service.KnowledgeSearchService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class EnterpriseSupportApplication {

    public static void main(String[] args) {
        var application = new SpringApplication(EnterpriseSupportApplication.class);
        var context = application.run(args);
        var env = context.getEnvironment();
        boolean sync = env.getProperty("enterprise.knowledge.sync-once", Boolean.class, false);
        boolean migrate = env.getProperty("enterprise.appointment.import-from-mongo", Boolean.class, false);
        if (!sync && !migrate) return;

        // Only the server operator can opt in. Registered support users have no sync privilege.
        try (context) {
            if (application.getWebApplicationType() != WebApplicationType.NONE || (sync && migrate)) {
                throw new IllegalStateException("Choose one maintenance operation in non-web mode");
            }
            if (sync) {
                var result = context.getBean(KnowledgeSearchService.class).sync();
                System.out.println("KNOWLEDGE_SYNC " + result.status());
            }
        }
    }
}
