package com.oryfolks.lms_backend.service;

import com.azure.identity.ClientSecretCredential;
import com.azure.identity.ClientSecretCredentialBuilder;
import com.microsoft.graph.models.BodyType;
import com.microsoft.graph.models.EmailAddress;
import com.microsoft.graph.models.ItemBody;
import com.microsoft.graph.models.Message;
import com.microsoft.graph.models.Recipient;
import com.microsoft.graph.serviceclient.GraphServiceClient;
import com.microsoft.graph.users.item.sendmail.SendMailPostRequestBody; // v6 specific
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

@Service
public class EmailService {

    @Value("${azure.activedirectory.tenant-id}")
    private String tenantId;

    @Value("${azure.activedirectory.client-id}")
    private String clientId;

    @Value("${azure.activedirectory.client-secret}")
    private String clientSecret;

    @Value("${azure.activedirectory.sender-email}")
    private String senderEmail;

    @Value("${app.frontend-url:https://lms.oryfolks.com}")
    private String lmsUrl;

    @Value("${proctoring.portal.url:https://oryskillset.oryfolks.com}")
    private String examPortalUrl;

    private GraphServiceClient graphClient;

    private String getLmsUrl() {
        if (lmsUrl != null && !lmsUrl.contains("localhost")) {
            return lmsUrl;
        }
        return "https://lms.oryfolks.com";
    }

    private String getExamPortalUrl() {
        if (examPortalUrl != null && !examPortalUrl.contains("localhost")) {
            return examPortalUrl;
        }
        return "https://oryskillset.oryfolks.com";
    }

    @PostConstruct
    public void init() {
        try {
            // v6: Directly pass TokenCredential to GraphServiceClient constructor
            ClientSecretCredential credential = new ClientSecretCredentialBuilder()
                    .clientId(clientId)
                    .clientSecret(clientSecret)
                    .tenantId(tenantId)
                    .build();

            graphClient = new GraphServiceClient(credential, "https://graph.microsoft.com/.default");

            System.out.println("EmailService: GraphServiceClient (v6) initialized successfully.");
        } catch (Exception e) {
            System.err.println("EmailService: Failed to initialize GraphServiceClient: " + e.getMessage());
        }
    }

    @Async
    public void sendWelcomeEmail(String to, String firstName) {
        System.out.println("EmailService: sendWelcomeEmail requested for " + to);
        String displayName = (firstName != null && !firstName.trim().isEmpty()) ? firstName.trim() : "Team Member";
        String subject = "Welcome to Oryfolks - Learning Management & Exam Portal";
        
        String lmsLink = getLmsUrl();
        String examLink = getExamPortalUrl();

        String bodyContent = "<div style=\"font-family: 'Segoe UI', Arial, sans-serif; max-width: 600px; margin: 0 auto; background-color: #ffffff; border: 1px solid #e2e8f0; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 6px rgba(0,0,0,0.05);\">" +
                "<div style=\"background: linear-gradient(135deg, #1e293b 0%, #0f172a 100%); padding: 32px 24px; text-align: center; color: white;\">" +
                "  <h1 style=\"margin: 0; font-size: 24px; font-weight: 700; letter-spacing: 0.5px;\">Welcome to Oryfolks</h1>" +
                "  <p style=\"margin: 8px 0 0 0; font-size: 14px; color: #cbd5e1;\">Learning Management &amp; Assessment Ecosystem</p>" +
                "</div>" +
                "<div style=\"padding: 32px 24px; color: #334155; line-height: 1.6;\">" +
                "  <p style=\"font-size: 16px; margin-top: 0;\">Dear <strong>" + displayName + "</strong>,</p>" +
                "  <p style=\"font-size: 15px;\">Welcome to Oryfolks! Your account has been successfully created. You now have access to both our internal Learning Management System and the Exam &amp; Assessment Portal.</p>" +
                "  <div style=\"margin: 28px 0; padding: 20px; background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 10px;\">" +
                "    <h3 style=\"margin: 0 0 8px 0; color: #1e293b; font-size: 16px;\">&#128218; Learning Management System (LMS)</h3>" +
                "    <p style=\"margin: 0 0 14px 0; font-size: 14px; color: #64748b;\">Access your assigned training courses, track your learning progress, and explore learning modules.</p>" +
                "    <a href=\"" + lmsLink + "\" style=\"display: inline-block; background-color: #4f46e5; color: #ffffff; padding: 10px 22px; font-size: 14px; font-weight: 600; text-decoration: none; border-radius: 6px;\">Access LMS Portal &rarr;</a>" +
                "  </div>" +
                "  <div style=\"margin: 28px 0; padding: 20px; background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 10px;\">" +
                "    <h3 style=\"margin: 0 0 8px 0; color: #1e293b; font-size: 16px;\">&#128221; Exam &amp; Assessment Portal</h3>" +
                "    <p style=\"margin: 0 0 14px 0; font-size: 14px; color: #64748b;\">Take scheduled proctored examinations, quizzes, and skill certifications.</p>" +
                "    <a href=\"" + examLink + "\" style=\"display: inline-block; background-color: #0284c7; color: #ffffff; padding: 10px 22px; font-size: 14px; font-weight: 600; text-decoration: none; border-radius: 6px;\">Access Exam Portal &rarr;</a>" +
                "  </div>" +
                "  <div style=\"margin-top: 24px; padding: 16px; background-color: #eef2ff; border-left: 4px solid #6366f1; border-radius: 4px;\">" +
                "    <p style=\"margin: 0; font-size: 13px; color: #3730a3; font-weight: 500;\">" +
                "      &#128161; <strong>Single Sign-On (SSO):</strong> You can seamlessly sign in to both portals using your official Microsoft 365 work credentials." +
                "    </p>" +
                "  </div>" +
                "  <p style=\"margin-top: 32px; font-size: 14px; color: #475569;\">If you have any questions or need assistance, please feel free to reach out to your administrator.</p>" +
                "  <p style=\"margin: 20px 0 0 0; font-size: 14px; color: #334155;\">Best Regards,<br/><strong>Oryfolks Team</strong></p>" +
                "</div>" +
                "<div style=\"background-color: #f1f5f9; padding: 16px; text-align: center; font-size: 12px; color: #94a3b8; border-top: 1px solid #e2e8f0;\">" +
                "  &copy; Oryfolks. All rights reserved." +
                "</div>" +
                "</div>";

        sendEmail(to, subject, bodyContent);
    }

    @Async
    public void sendWelcomeEmail(String to, String firstName, String username, String initialPassword, String resetLink) {
        // Delegates to the clean welcome email without passwords or password reset links
        sendWelcomeEmail(to, firstName);
    }

    @Async
    public void sendPasswordResetEmail(String to, String resetLink) {
        String subject = "Password Reset Request - Oryfolks LMS";
        String bodyContent = "Dear User,<br/><br/>" +
                "You have requested to reset your password.<br/><br/>" +
                "Click the button below to reset it:<br/><br/>" +
                "<div style='text-align: center; margin: 30px 0;'>" +
                "  <a href='" + resetLink + "' style='background-color: #6366f1; color: white; padding: 12px 24px; text-decoration: none; border-radius: 5px; font-weight: bold; display: inline-block;'>Reset Password</a>" +
                "</div>" +
                "If you did not request this, please ignore this email.<br/><br/>" +
                "Best Regards,<br/>" +
                "<strong>Oryfolks LMS Team</strong>";

        sendEmail(to, subject, bodyContent);
    }

    @Async
    public void sendCourseReminder(String to, String employeeName, String courseName, LocalDate deadline,
            Integer progress) {
        String subject = "Reminder: Course Deadline Approaching - " + courseName;
        String bodyContent = "Hi " + employeeName + ",<br/><br/>" +
                "This is a friendly reminder regarding your assigned course: <strong>" + courseName
                + "</strong>.<br/><br/>" +
                "Current Progress: " + progress + "%<br/>" +
                "Deadline: " + deadline + "<br/><br/>" +
                "Please ensure you complete the course on time.<br/><br/>" +
                "Best Regards,<br/>" +
                "Your Manager";

        sendEmail(to, subject, bodyContent);
    }

    private void sendEmail(String to, String subject, String bodyContent) {
        if (graphClient == null) {
            System.err.println("EmailService: Graph client is not initialized. Cannot send email.");
            return;
        }

        try {
            // v6: SendMailPostRequestBody is used instead of passing Message object
            // directly to sendMail
            SendMailPostRequestBody sendMailPostRequestBody = new SendMailPostRequestBody();

            Message message = new Message();
            message.setSubject(subject); // v6 uses setters often, but public fields might remain. Using setters is
                                         // safer.
            // Wait, v6 generated models usually use setters. Let's check.
            // Actually v6 models have public fields but setters are 'setSubject'.

            ItemBody body = new ItemBody();
            body.setContentType(BodyType.Html); // Enum case might differ? v6 uses BodyType.Html
            body.setContent(bodyContent);
            message.setBody(body);

            LinkedList<Recipient> toRecipientsList = new LinkedList<Recipient>();
            Recipient toRecipients = new Recipient();
            EmailAddress emailAddress = new EmailAddress();
            emailAddress.setAddress(to);
            toRecipients.setEmailAddress(emailAddress);
            toRecipientsList.add(toRecipients);
            message.setToRecipients(toRecipientsList);

            sendMailPostRequestBody.setMessage(message);
            sendMailPostRequestBody.setSaveToSentItems(false);

            // v6 Fluent API: users().byUserId(id).sendMail().post(body)
            graphClient.users().byUserId(senderEmail).sendMail().post(sendMailPostRequestBody);

            System.out.println("EmailService: Email sent successfully to " + to + " via Microsoft Graph API v6.");

        } catch (Exception e) {
            System.err.println("CRITICAL: EmailService failed to send email to " + to);
            System.err.println("Sender: " + senderEmail);
            System.err.println("Exception Type: " + e.getClass().getName());
            System.err.println("Error Message: " + e.getMessage());

            // Print full stack trace to the console for deep debugging
            e.printStackTrace();

            if (e.getCause() != null) {
                System.err.println("Root Cause: " + e.getCause().getMessage());
            }
        }
    }
}
