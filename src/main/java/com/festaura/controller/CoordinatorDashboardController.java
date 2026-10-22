package com.festaura.controller;

import com.festaura.model.College;
import com.festaura.model.Registration;
import com.festaura.model.User;
import com.festaura.service.CollegeService;
import com.festaura.service.RegistrationService;
import com.festaura.service.UserService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

import java.util.List;

/** Screen 5: College Dashboard (participant count and registrations for the coordinator's college). */
public class CoordinatorDashboardController {

    @FXML private Label welcomeLabel;
    @FXML private Label collegeLabel;
    @FXML private Label participantCountLabel;
    @FXML private Label registrationCountLabel;
    @FXML private Label limitLabel;
    @FXML private Label messageLabel;
    @FXML private TableView<User> participantTable;
    @FXML private TableColumn<User, String> pNameColumn;
    @FXML private TableColumn<User, String> pEmailColumn;
    @FXML private TableColumn<User, String> pPhoneColumn;
    @FXML private TableView<Registration> registrationTable;
    @FXML private TableColumn<Registration, String> rEventColumn;
    @FXML private TableColumn<Registration, String> rParticipantColumn;
    @FXML private TableColumn<Registration, String> rStatusColumn;

    private final CollegeService collegeService = new CollegeService();
    private final UserService userService = new UserService();
    private final RegistrationService registrationService = new RegistrationService();

    private record Data(College college, List<User> participants, List<Registration> registrations) {
    }

    @FXML
    private void initialize() {
        User me = Session.getCurrentUser();
        welcomeLabel.setText("Welcome, " + me.getFullName());
        pNameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFullName()));
        pEmailColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEmail()));
        pPhoneColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getPhone() == null ? "" : c.getValue().getPhone()));
        rEventColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEventName()));
        rParticipantColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getParticipantName()));
        rStatusColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEventStatus().getLabel()));

        if (me.getCollegeId() == null) {
            messageLabel.setText("Your account isn't linked to a college. Ask the Super Admin to fix this.");
            return;
        }
        int collegeId = me.getCollegeId();
        FxAsync.run(() -> new Data(collegeService.findById(collegeId),
                        userService.participantsOfCollege(collegeId),
                        registrationService.forCollege(collegeId)),
                data -> {
                    collegeLabel.setText(data.college() == null ? "" : data.college().toString());
                    limitLabel.setText(data.college() == null || data.college().getMaxParticipantsPerEvent() == 0
                            ? "No limit" : String.valueOf(data.college().getMaxParticipantsPerEvent()));
                    participantCountLabel.setText(String.valueOf(data.participants().size()));
                    registrationCountLabel.setText(String.valueOf(data.registrations().size()));
                    participantTable.setItems(FXCollections.observableArrayList(data.participants()));
                    registrationTable.setItems(FXCollections.observableArrayList(data.registrations()));
                },
                ex -> messageLabel.setText("Could not load college data: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleSettings() {
        Navigation.openSettings();
    }

    @FXML
    private void handleLogout() {
        Navigation.logout();
    }
}
