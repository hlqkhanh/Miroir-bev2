package com.miroir.controller.reporting;

import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.reporting.*;
import com.miroir.application.reporting.command.ActivitySimulationCommand;
import com.miroir.application.reporting.command.CustomerDeletionCommand;
import com.miroir.application.reporting.query.ActivityTargetsQuery;
import com.miroir.application.reporting.query.CustomerReportQuery;
import com.miroir.application.reporting.query.RevenuePeriodQuery;
import com.miroir.controller.reporting.response.CustomerAnalyticsResponse;
import com.miroir.controller.reporting.response.DeletionResponse;
import com.miroir.controller.reporting.response.RevenueResponse;
import com.miroir.controller.reporting.response.SimulationResponse;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class AdminReportsController {

    private final CustomerAnalyticsSupport customers;

    private final CustomerOperationsSupport operations;

    private final RevenueReportSupport revenue;

    private final ResponseMapper responses;

    public AdminReportsController(
        CustomerAnalyticsSupport customerAnalyticsSupport,
        CustomerOperationsSupport customerOperationsSupport,
        RevenueReportSupport revenueReportSupport,
        ResponseMapper responses
    ) {
        customers = customerAnalyticsSupport;
        operations = customerOperationsSupport;
        revenue = revenueReportSupport;
        this.responses = responses;
    }

    @GetMapping("/customers/analytics")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<CustomerAnalyticsResponse> customers(
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            CustomerReportQuery.class
        );
        var customerAnalyticsData = customers.analytics(query);
        CustomerAnalyticsResponse customerAnalyticsResponse = responses.read(
            customerAnalyticsData,
            CustomerAnalyticsResponse.class
        );
        return ResultUtil.data(customerAnalyticsResponse);
    }

    @GetMapping("/revenue")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<RevenueResponse> revenue(
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            RevenuePeriodQuery.class
        );
        var report = responses.payload(revenue.report(query), RevenueResponse.class);
        return ResultUtil.data(report);
    }

    private double target(
        Object body,
        Object query,
        double fallback
    ) {
        double value =
                body != null ? numberValue(body) : query != null ? numberValue(query) : fallback;
        return value == 0 ? fallback : value;
    }

    @PostMapping("/customers/simulate-activity")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<SimulationResponse> simulate(
        @RequestBody(required = false) ActivitySimulationCommand requestInput,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            ActivityTargetsQuery.class
        );
        var requestCommand =
                requestInput == null
                        ? new com.miroir.application.reporting.command.ActivitySimulationCommand(
                                null, null)
                        : requestInput;
        var result = responses.payload(
            operations.simulate(target(requestCommand.targetMau(), query.targetMau(), 88), false),
            SimulationResponse.class
        );
        return ResultUtil.data(result);
    }

    @PostMapping("/customers/simulate-views")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<SimulationResponse> views(
        @RequestBody(required = false) ActivitySimulationCommand requestInput,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            ActivityTargetsQuery.class
        );
        var requestCommand =
                requestInput == null
                        ? new com.miroir.application.reporting.command.ActivitySimulationCommand(
                                null, null)
                        : requestInput;
        var result = responses.payload(
            operations.simulate(
                target(requestCommand.targetViews(), query.targetViews(), 146),
                true
            ),
            SimulationResponse.class
        );
        return ResultUtil.data(result);
    }

    @PostMapping("/customers/revert-activity")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<SimulationResponse> revert() {
        return responses.result(operations.revert(), SimulationResponse.class, 200);
    }

    private ResultMessage<DeletionResponse> delete(
        CustomerDeletionCommand inputCommand,
        String id
    ) {
        var ids =
                (inputCommand.ids() != null)
                        ? listOrEmpty(inputCommand.ids())
                        : !str(inputCommand.id()).isEmpty()
                                ? List.of(str(inputCommand.id()))
                                : id != null ? List.of(id) : List.<String>of();
        var emails =
                (inputCommand.emails() != null)
                        ? listOrEmpty(inputCommand.emails())
                        : !str(inputCommand.email()).isEmpty()
                                ? List.of(str(inputCommand.email()))
                                : List.<String>of();
        return responses.result(operations.delete(ids, emails), DeletionResponse.class, 200);
    }

    @DeleteMapping("/customers/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<DeletionResponse> delete(
        @PathVariable String id,
        @RequestBody(required = false) CustomerDeletionCommand requestInput
    ) {
        var requestCommand =
                requestInput == null
                        ? new com.miroir.application.reporting.command.CustomerDeletionCommand(
                                null, null, null, null)
                        : requestInput;
        return delete(requestCommand, id);
    }

    @PostMapping("/customers/delete")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<DeletionResponse> delete(
        @RequestBody CustomerDeletionCommand requestInput
    ) {
        var requestCommand =
                requestInput == null
                        ? new com.miroir.application.reporting.command.CustomerDeletionCommand(
                                null, null, null, null)
                        : requestInput;
        return delete(requestCommand, null);
    }
}
