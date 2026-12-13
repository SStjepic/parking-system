package rs.ac.uns.sep.team15.bank.customer.dto;

import java.time.LocalDate;

import rs.ac.uns.sep.team15.bank.customer.model.BankCustomer;

public record CustomerProfile(
        String fullName,
        String firstName,
        String lastName,
        String email,
        LocalDate dateOfBirth,
        String nationality,
        String country,
        String city,
        String street,
        String streetNumber,
        String postalCode,
        String phoneNumber) {

    public static CustomerProfile from(BankCustomer customer) {
        return new CustomerProfile(customer.getFullName(), customer.getFirstName(), customer.getLastName(),
                customer.getEmail(), customer.getDateOfBirth(), customer.getNationality(), customer.getCountry(),
                customer.getCity(), customer.getStreet(), customer.getStreetNumber(), customer.getPostalCode(),
                customer.getPhoneNumber());
    }
}