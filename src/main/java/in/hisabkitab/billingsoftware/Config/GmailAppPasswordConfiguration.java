package in.hisabkitab.billingsoftware.Config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Locale;

@Configuration
public class GmailAppPasswordConfiguration {
    @Bean
    static BeanPostProcessor normalizeGmailAppPassword() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof JavaMailSenderImpl mailSender
                        && mailSender.getHost() != null
                        && mailSender.getHost().toLowerCase(Locale.ROOT).endsWith("gmail.com")
                        && mailSender.getPassword() != null) {
                    mailSender.setPassword(mailSender.getPassword().replaceAll("\\s+", ""));
                }
                return bean;
            }
        };
    }
}
