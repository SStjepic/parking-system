package rs.ac.uns.sep.team15.bank.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.card.validation.CardHolderName;

class CardHolderNameTest {

    @Test
    void normalizesDiacriticsAndCase() {
        assertEquals("PETAR PETROVIC", CardHolderName.normalize("Petar Petrović"));
        assertEquals("CESLAV SUSNJAR ZZ", CardHolderName.normalize("Česlav Šušnjar Žž"));
        assertEquals("DJORDJE DJOKOVIC", CardHolderName.normalize("Đorđe Đoković"));
        assertEquals("MILICA CIRIC", CardHolderName.normalize("Milica Ćirić"));
    }

    @Test
    void collapsesWhitespace() {
        assertEquals("ANA MARIA KOVAC", CardHolderName.normalize("  ana   maria\tkovac "));
    }

    @Test
    void differentSpellingsOfSameNameMatch() {
        assertTrue(CardHolderName.matches("petar petrovic", "PETAR PETROVIĆ"));
        assertFalse(CardHolderName.matches("PETAR PETROVIC", "PETAR PETROVICH"));
    }

    @Test
    void validatesCharactersAndLength() {
        assertTrue(CardHolderName.isValid("Petar Petrović"));
        assertTrue(CardHolderName.isValid("Ann-Marie O'Neil Jr."));
        assertFalse(CardHolderName.isValid(null));
        assertFalse(CardHolderName.isValid(""));
        assertFalse(CardHolderName.isValid("A"));
        assertFalse(CardHolderName.isValid("Petar123"));
        assertFalse(CardHolderName.isValid("Петар Петровић"));
        assertFalse(CardHolderName.isValid("A".repeat(27)));
        assertTrue(CardHolderName.isValid("A".repeat(26)));
    }

    @Test
    void forCardTruncatesLongNames() {
        String longName = "Aleksandar Konstantinovic Petrovic Njegos";
        String result = CardHolderName.forCard(longName);
        assertTrue(result.length() <= 26);
        assertTrue(CardHolderName.isValid(result));
    }
}