package rs.ac.uns.sep.team15.bank.customer.dto;

import java.util.List;

public record EmployeeCustomerDirectoryPage(
        List<EmployeeCustomerDirectoryItem> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext) {
}