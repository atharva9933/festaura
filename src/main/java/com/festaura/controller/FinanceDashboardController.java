package com.festaura.controller;

import com.festaura.dao.FinanceDAO;
import com.festaura.service.FinanceService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;

/** Super Admin: revenue vs expenses, sponsor contributions and the break-even message. */
public class FinanceDashboardController {

    @FXML private Label messageLabel;
    @FXML private Label incomeLabel;
    @FXML private Label expenseLabel;
    @FXML private Label netLabel;
    @FXML private Label breakEvenLabel;
    @FXML private TableView<FinanceDAO.CategoryTotal> incomeTable;
    @FXML private TableColumn<FinanceDAO.CategoryTotal, String> incomeCategoryColumn;
    @FXML private TableColumn<FinanceDAO.CategoryTotal, String> incomeAmountColumn;
    @FXML private TableView<FinanceDAO.CategoryTotal> expenseTable;
    @FXML private TableColumn<FinanceDAO.CategoryTotal, String> expenseCategoryColumn;
    @FXML private TableColumn<FinanceDAO.CategoryTotal, String> expenseAmountColumn;
    @FXML private TableView<FinanceDAO.EventFees> feesTable;
    @FXML private TableColumn<FinanceDAO.EventFees, String> feeEventColumn;
    @FXML private TableColumn<FinanceDAO.EventFees, String> feeCountColumn;
    @FXML private TableColumn<FinanceDAO.EventFees, String> feeAmountColumn;
    @FXML private TableView<FinanceDAO.SponsorTotal> sponsorTable;
    @FXML private TableColumn<FinanceDAO.SponsorTotal, String> sponsorColumn;
    @FXML private TableColumn<FinanceDAO.SponsorTotal, String> tierColumn;
    @FXML private TableColumn<FinanceDAO.SponsorTotal, String> sponsorAmountColumn;
    @FXML private ComboBox<String> sponsorCombo;
    @FXML private TextField tierField;
    @FXML private TextField sponsorAmountField;
    @FXML private TextField sponsorNotesField;
    @FXML private TextField expenseCategoryField;
    @FXML private TextField expenseAmountField;
    @FXML private TextField expenseNotesField;

    private final FinanceService financeService = new FinanceService();

    private record Data(FinanceService.Summary summary, List<String> sponsors) {
    }

    @FXML
    private void initialize() {
        incomeCategoryColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().category()));
        incomeAmountColumn.setCellValueFactory(c -> new SimpleStringProperty(FinanceService.money(c.getValue().amount())));
        expenseCategoryColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().category()));
        expenseAmountColumn.setCellValueFactory(c -> new SimpleStringProperty(FinanceService.money(c.getValue().amount())));
        feeEventColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().event()));
        feeCountColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().payments())));
        feeAmountColumn.setCellValueFactory(c -> new SimpleStringProperty(FinanceService.money(c.getValue().amount())));
        sponsorColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().company()));
        tierColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().tier() == null ? "" : c.getValue().tier()));
        sponsorAmountColumn.setCellValueFactory(c -> new SimpleStringProperty(FinanceService.money(c.getValue().amount())));
        sponsorTable.setPlaceholder(new Label("No tracked sponsors yet. Add one below."));
        reload();
    }

    private void reload() {
        FxAsync.run(() -> {
            var user = Session.getCurrentUser();
            return new Data(financeService.summary(user), financeService.sponsorNames(user));
        }, data -> {
            sponsorCombo.setItems(FXCollections.observableArrayList(data.sponsors()));
            FinanceService.Summary s = data.summary();
            if (s == null) {
                breakEvenLabel.setText("No fest found yet.");
                return;
            }
            incomeLabel.setText("Rs " + FinanceService.money(s.totalIncome()));
            expenseLabel.setText("Rs " + FinanceService.money(s.totalExpenses()));
            netLabel.setText("Rs " + FinanceService.money(s.net()));
            breakEvenLabel.setText(s.breakEven());
            incomeTable.setItems(FXCollections.observableArrayList(s.income()));
            expenseTable.setItems(FXCollections.observableArrayList(s.expenses()));
            feesTable.setItems(FXCollections.observableArrayList(s.topFees()));
            sponsorTable.setItems(FXCollections.observableArrayList(s.sponsors()));
        }, ex -> fail("Could not load finances: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleAddExpense() {
        String category = expenseCategoryField.getText();
        String amount = expenseAmountField.getText();
        String notes = expenseNotesField.getText();
        act(() -> {
            financeService.addExpense(Session.getCurrentUser(), category, amount, notes);
            return "Expense recorded.";
        }, () -> {
            expenseCategoryField.clear();
            expenseAmountField.clear();
            expenseNotesField.clear();
        });
    }

    @FXML
    private void handleAddSponsorship() {
        String company = sponsorCombo.getEditor().getText();
        String tier = tierField.getText();
        String amount = sponsorAmountField.getText();
        String notes = sponsorNotesField.getText();
        act(() -> {
            financeService.addSponsorship(Session.getCurrentUser(), company, tier, amount, notes);
            return "Sponsorship recorded.";
        }, () -> {
            sponsorCombo.getEditor().clear();
            tierField.clear();
            sponsorAmountField.clear();
            sponsorNotesField.clear();
        });
    }

    private void act(Callable<String> action, Runnable afterSuccess) {
        FxAsync.run(action, msg -> {
            messageLabel.getStyleClass().setAll("success-label");
            messageLabel.setText(msg);
            afterSuccess.run();
            reload();
        }, ex -> fail(FxAsync.message(ex)));
    }

    private void fail(String text) {
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText(text);
    }

    @FXML
    private void handleBack() {
        Navigation.goHome();
    }
}
