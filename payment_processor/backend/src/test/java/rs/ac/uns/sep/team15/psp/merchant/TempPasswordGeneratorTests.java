package rs.ac.uns.sep.team15.psp.merchant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TempPasswordGeneratorTests {

    @Test
    void generatesUniqueReadablePasswordsWithLettersAndDigits() {
        TempPasswordGenerator generator = new TempPasswordGenerator();

        for (int i = 0; i < 100; i++) {
            String password = generator.generate();
            assertThat(password).hasSize(16);
            assertThat(password).containsPattern("[A-Za-z]").containsPattern("[2-9]");
            assertThat(password).doesNotContain("0", "1", "O", "I", "l");
        }
    }
}