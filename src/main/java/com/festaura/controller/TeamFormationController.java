package com.festaura.controller;

import com.festaura.dao.TeamDAO;
import com.festaura.service.TeamService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.util.List;
import java.util.concurrent.Callable;

/** Screen: cross-college team matching for DUO / TEAM events. */
public class TeamFormationController {

    @FXML private ComboBox<TeamDAO.TeamEvent> eventCombo;
    @FXML private Label limitLabel;
    @FXML private Label messageLabel;
    @FXML private TableView<TeamDAO.TeamRow> teamTable;
    @FXML private TableColumn<TeamDAO.TeamRow, String> teamColumn;
    @FXML private TableColumn<TeamDAO.TeamRow, String> captainColumn;
    @FXML private TableColumn<TeamDAO.TeamRow, String> sizeColumn;
    @FXML private Button joinButton;
    @FXML private TextField teamNameField;
    @FXML private Button createButton;
    @FXML private TableView<TeamDAO.Seeker> seekerTable;
    @FXML private TableColumn<TeamDAO.Seeker, String> seekerColumn;
    @FXML private TableColumn<TeamDAO.Seeker, String> seekerCollegeColumn;
    @FXML private TableView<TeamDAO.RequestRow> requestTable;
    @FXML private TableColumn<TeamDAO.RequestRow, String> reqTeamColumn;
    @FXML private TableColumn<TeamDAO.RequestRow, String> reqEventColumn;
    @FXML private TableColumn<TeamDAO.RequestRow, String> reqPersonColumn;
    @FXML private TableColumn<TeamDAO.RequestRow, String> reqCollegeColumn;
    @FXML private Button acceptButton;
    @FXML private Button declineButton;

    private final TeamService teamService = new TeamService();

    private record Snapshot(List<TeamDAO.TeamRow> teams, List<TeamDAO.Seeker> seekers) {
    }

    @FXML
    private void initialize() {
        teamColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().teamName()));
        captainColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().captain()));
        sizeColumn.setCellValueFactory(c -> {
            TeamDAO.TeamEvent ev = eventCombo.getValue();
            return new SimpleStringProperty(c.getValue().members() + (ev == null ? "" : " / " + ev.maxTeamSize()));
        });
        seekerColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        seekerCollegeColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().college())));
        reqTeamColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().teamName()));
        reqEventColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().eventName()));
        reqPersonColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().requester()));
        reqCollegeColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().college())));
        teamTable.setPlaceholder(new Label("No teams yet. Create the first one."));
        seekerTable.setPlaceholder(new Label("Everyone registered has a team."));
        requestTable.setPlaceholder(new Label("No pending requests."));

        joinButton.disableProperty().bind(teamTable.getSelectionModel().selectedItemProperty().isNull());
        acceptButton.disableProperty().bind(requestTable.getSelectionModel().selectedItemProperty().isNull());
        declineButton.disableProperty().bind(requestTable.getSelectionModel().selectedItemProperty().isNull());
        createButton.disableProperty().bind(eventCombo.valueProperty().isNull());
        eventCombo.valueProperty().addListener((obs, old, ev) -> loadEvent(ev));

        FxAsync.run(() -> teamService.teamEvents(Session.getCurrentUser()), events -> {
            eventCombo.setItems(FXCollections.observableArrayList(events));
            if (events.isEmpty()) {
                info("You are not registered for any duo or team event yet. Register for one first.");
            } else {
                eventCombo.getSelectionModel().selectFirst();
            }
        }, ex -> fail(FxAsync.message(ex)));
        loadRequests();
    }

    private void loadEvent(TeamDAO.TeamEvent ev) {
        teamTable.getItems().clear();
        seekerTable.getItems().clear();
        limitLabel.setText(ev == null ? "" : "Team size " + ev.minTeamSize() + " to " + ev.maxTeamSize());
        if (ev == null) return;
        FxAsync.run(() -> new Snapshot(teamService.teams(ev.eventId()),
                        teamService.lookingForTeam(Session.getCurrentUser(), ev.eventId())),
                s -> {
                    teamTable.setItems(FXCollections.observableArrayList(s.teams()));
                    seekerTable.setItems(FXCollections.observableArrayList(s.seekers()));
                }, ex -> fail(FxAsync.message(ex)));
    }

    private void loadRequests() {
        FxAsync.run(() -> teamService.incomingRequests(Session.getCurrentUser()),
                rows -> requestTable.setItems(FXCollections.observableArrayList(rows)),
                ex -> fail(FxAsync.message(ex)));
    }

    @FXML
    private void handleCreate() {
        TeamDAO.TeamEvent ev = eventCombo.getValue();
        if (ev == null) return;
        String name = teamNameField.getText();
        act(() -> {
            teamService.createTeam(Session.getCurrentUser(), ev, name);
            return "Team created. Others can now ask to join.";
        }, () -> teamNameField.clear());
    }

    @FXML
    private void handleJoin() {
        TeamDAO.TeamEvent ev = eventCombo.getValue();
        TeamDAO.TeamRow team = teamTable.getSelectionModel().getSelectedItem();
        if (ev == null || team == null) return;
        act(() -> {
            teamService.requestToJoin(Session.getCurrentUser(), ev, team);
            return "Request sent to " + team.captain() + ".";
        }, null);
    }

    @FXML
    private void handleAccept() {
        respond(true);
    }

    @FXML
    private void handleDecline() {
        respond(false);
    }

    private void respond(boolean accept) {
        TeamDAO.RequestRow row = requestTable.getSelectionModel().getSelectedItem();
        if (row == null) return;
        act(() -> teamService.respond(Session.getCurrentUser(), row.requestId(), accept), null);
    }

    /** Runs a service action off the FX thread, shows its message, then refreshes every list. */
    private void act(Callable<String> action, Runnable afterSuccess) {
        FxAsync.run(action, msg -> {
            ok(msg);
            if (afterSuccess != null) afterSuccess.run();
            loadEvent(eventCombo.getValue());
            loadRequests();
        }, ex -> {
            fail(FxAsync.message(ex));
            loadEvent(eventCombo.getValue());
            loadRequests();
        });
    }

    @FXML
    private void handleBack() {
        Navigation.goHome();
    }

    private void ok(String text) {
        messageLabel.getStyleClass().setAll("success-label");
        messageLabel.setText(text);
    }

    private void info(String text) {
        messageLabel.getStyleClass().setAll("muted");
        messageLabel.setText(text);
    }

    private void fail(String text) {
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText(text);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
