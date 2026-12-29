package gg.modl.backend.ticket.settings;

import gg.modl.backend.ticket.settings.TicketFormSettings.FormField;
import gg.modl.backend.ticket.settings.TicketFormSettings.FormSection;
import gg.modl.backend.ticket.settings.TicketFormSettings.TicketForm;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class DefaultTicketForms {
    private static final String TEXT = "text";
    private static final String TEXTAREA = "textarea";
    private static final String CHECKBOX = "checkbox";
    private static final String DROPDOWN = "dropdown";
    private static final String FILE_UPLOAD = "file_upload";
    private static final String FIRST_SECTION_TITLE = "General";

    private DefaultTicketForms() {
    }

    public static TicketFormSettings create() {
        return TicketFormSettings.builder().bug(bug()).support(support()).application(application()).build();
    }

    private static TicketForm bug() {
        return form(List.of(firstSection("1753243782799",
            required("1753243804677", TEXTAREA, "Bug", "Describe the bug in full detail"),
            required("1753243846548", TEXTAREA, "Environment", "Game/server, client version, and any other relevant conditions"),
            required("1753243865490", TEXTAREA, "Steps to reproduce"),
            optional("1753243883567", TEXTAREA, "Anything else"),
            optional("1753243946458", FILE_UPLOAD, "Attachments"))));
    }

    private static TicketForm support() {
        return form(List.of(firstSection("1753243900648",
            required("1753243961223", TEXTAREA, "How can we help?"),
            optional("1753243997358", FILE_UPLOAD, "Attachments"))));
    }

    private static TicketForm application() {
        List<Section> sections = new ArrayList<>();
        sections.add(firstSection("1753244011186",
            required("1753244313811", TEXT, "First name"),
            required("1753244038340", TEXT, "Discord username", "Starting with @"),
            required("1753244070995", TEXT, "Age"),
            required("1753244166086", TEXT, "Region and time zone", "For example NA, Eastern Time"),
            required("1753244525756", TEXT, "Languages you speak", "With your fluency in each"),
            required("1753244114967", CHECKBOX, "Do you have access to both a working microphone and recording software?"),
            position()));
        for (StaffPosition position : StaffPosition.values()) {
            sections.add(new Section(position.sectionId(), position.title(), true, questionsFor(position)));
        }
        return form(sections);
    }

    private static FormField position() {
        Map<String, String> sectionOfPosition = new LinkedHashMap<>();
        for (StaffPosition position : StaffPosition.values()) {
            sectionOfPosition.put(position.title(), position.sectionId());
        }
        FormField field = required("1753244244863", DROPDOWN, "Position");
        field.setOptions(List.copyOf(sectionOfPosition.keySet()));
        field.setOptionSectionMapping(sectionOfPosition);
        return field;
    }

    private static List<FormField> questionsFor(StaffPosition position) {
        return switch (position) {
            case MODERATOR -> moderatorQuestions();
            case BUILDER -> builderQuestions();
            case DEVELOPER -> developerQuestions();
            case MEDIA -> mediaQuestions();
        };
    }

    private static List<FormField> moderatorQuestions() {
        return List.of(
            required("1753244506417", TEXTAREA, "Have you ever been banned or muted on this server? If yes, what have you learned moving forward?",
                "If so, please explain each occurrence."),
            required("1753244551193", TEXTAREA, "Describe your moderation background and previous experience.",
                "Any community counts, not only Minecraft servers. Add references for notable experience."),
            required("1753244585381", TEXTAREA, "Why do you want to become a moderator on this server?"),
            required("1753244603377", TEXT, "How much time do you see yourself committing to the server?"),
            required("1753244687326", TEXTAREA,
                "You are a Moderator with the ability to mute and ban. You are playing on the server with a friend and come across a player who you think is hacking. They kill your friend, but then you kill them. What do you do in this situation?"),
            required("1753244762984", TEXTAREA,
                "You are a Moderator with the ability to mute and ban. You are spectating a player who you believe is hacking, but multiple chat reports come in about a player in another gamemode who is being violently disruptive in chat. Somehow, you are the only moderator online. How do you handle the two situations?"),
            required("1753244861431", TEXTAREA,
                "You are a Moderator with the ability to mute and ban. You see 5+ reports come in accusing the same player of breaking the chat rules. You join the server where the situation is taking place and open the accused player's recent chat history. You see that they were being rude, but haven't actually broken a rule. When you decide that they are not guilty, the same group reports the player again, and sends you multiple private messages calling you a bad moderator for not muting the player. What's the first step in dealing with this situation? Explain how this step will move towards resolving the conflict."),
            required("1753244931272", TEXTAREA,
                "You are the newest Moderator on the team. While you are spectating a game, you witness a Sr. Moderator mining suspiciously. In a matter of minutes, you get enough evidence that suggests that the Sr. Moderator may likely be x-raying. Suddenly, they head to the surface and do nothing suspicious for the rest of your time spectating them. How do you proceed?"),
            required("1753245023983", TEXTAREA,
                "You are a Moderator with the ability to mute and ban. You notice a well-known streamer/YouTuber closely affiliated with the server is nicked. They message a player words encouraging suicide under their disguised alias. What steps do you take to resolve the situation?"));
    }

    private static List<FormField> builderQuestions() {
        return List.of(
            required("1753245081481", TEXTAREA, "Do you have experience building for other servers?"),
            required("1753245137086", TEXTAREA, "Please provide proof of previous work in link form here (Imgur, YouTube, etc)"),
            optional("1753245154307", TEXTAREA, "Anything else you would like to say?"));
    }

    private static List<FormField> developerQuestions() {
        return List.of(
            required("1753245191475", TEXTAREA, "Why do you want to be a developer on this server?"),
            required("1753245262717", TEXTAREA, "Do you have experience developing for other servers?"),
            required("1753245280773", TEXT, "Please provide proof of previous work in the form of a GitHub link"),
            optional("1753245291714", TEXTAREA, "Anything else you would like to say?"));
    }

    private static List<FormField> mediaQuestions() {
        return List.of(
            required("1753245348514", TEXT, "Have you ever been banned or muted on this server? If yes, what have you learned moving forward?",
                "If so, please explain each occurrence."),
            required("1753245358313", TEXT, "A link to your YouTube and/or Stream Channel"),
            required("1753245471763", CHECKBOX,
                "We will email the contact email listed on the channel for proof of ownership, please verify it is accurate and actively monitored."),
            optional("1753245511672", TEXTAREA, "Anything else you would like to say?"));
    }

    private static TicketForm form(List<Section> sections) {
        List<FormField> fields = new ArrayList<>();
        List<FormSection> numbered = new ArrayList<>();
        for (Section section : sections) {
            numbered.add(FormSection.builder()
                .id(section.id())
                .title(section.title())
                .order(numbered.size())
                .hideByDefault(section.hideByDefault())
                .build());
            int order = 0;
            for (FormField field : section.fields()) {
                field.setSectionId(section.id());
                field.setOrder(order++);
                fields.add(field);
            }
        }
        return TicketForm.builder().fields(fields).sections(numbered).build();
    }

    private static Section firstSection(String id, FormField... fields) {
        return new Section(id, FIRST_SECTION_TITLE, false, List.of(fields));
    }

    private static FormField required(String id, String type, String label) {
        return FormField.builder().id(id).type(type).label(label).required(true).build();
    }

    private static FormField required(String id, String type, String label, String description) {
        FormField field = required(id, type, label);
        field.setDescription(description);
        return field;
    }

    private static FormField optional(String id, String type, String label) {
        return FormField.builder().id(id).type(type).label(label).required(false).build();
    }

    private record Section(String id, String title, boolean hideByDefault, List<FormField> fields) {
    }
}
