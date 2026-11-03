package com.example.basehome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SearchTextTest {
    @Test
    public void normalizesYoAndYeEquivalently() {
        assertTrue(SearchText.equalsNormalized("улица Сёмашко", "улица Семашко"));
        assertTrue(SearchText.matchesAllTokens("улица Сёмашко, 68", "семашко 68"));
    }

    @Test
    public void allTokensCanMatchAcrossStreetAndHouseFields() {
        String searchable = "проспект Мира 68";
        assertTrue(SearchText.matchesAllTokens(searchable, "мира 68"));
        assertFalse(SearchText.matchesAllTokens(searchable, "мира 69"));
    }

    @Test
    public void physicalAddressKeysMatchWhenSectorStreetNameOmitsGivenName() {
        String physicalAddressKey = GoogleAddress.parseStreetHouseKey("Семенова", "14");

        assertTrue(GoogleAddress.parseStreetHouseMatchKeys("Георгия Семёнова ул. 14, 34")
                .contains(physicalAddressKey));
        assertTrue(GoogleAddress.parseStreetHouseMatchKeys("Георгия Семёнова", "14")
                .contains(physicalAddressKey));
        assertEquals("георгиясеменова14",
                GoogleAddress.parseStreetHouseKey("Георгия Семёнова", "14"));
        assertEquals("семенова14", physicalAddressKey);
    }

    @Test
    public void physicalAddressKeysMatchTaskAddressWhenYoIsPresentInEitherSource() {
        String exportedTaskKey = GoogleAddress.parseStreetHouseKey("улица Сёмашко, 68");
        String physicalAddressKey = GoogleAddress.parseStreetHouseKey("улица Семашко", "68");
        assertTrue(GoogleAddress.parseStreetHouseMatchKeys("улица Семашко", "68")
                .contains(exportedTaskKey));
        assertEquals(exportedTaskKey, physicalAddressKey);
        assertEquals(TaskItem.cityAddressKey("Могилёв", exportedTaskKey),
                TaskItem.cityAddressKey("Могилев", physicalAddressKey));
    }

    @Test
    public void parsesCityFromCtvRowsWhenPhoneIsPresent() {
        TaskItem task = TaskItem.fromRowString(
                "M035.65 Connectivity CTV, 03.11.2026 07:00, КГ_Илья Филиппов_375239593716, "
                        + "Георгия Семёнова ул. 14, 34, 000207772442, Лавренов Петр Петрович, "
                        + "375297424329, Расширенный КТВ 2, CTV, Орша 1");

        assertEquals("Орша", task.getCity());
        assertEquals("Георгия Семёнова ул. 14, 34", task.getAddress());
        assertEquals("Расширенный КТВ 2", task.getTariff());
        assertEquals("CTV", task.getTechnology());
    }

    @Test
    public void parsesCityFromCtvRowsWithBlankPhoneField() {
        TaskItem task = TaskItem.fromRowString(
                "M035.55 Disconnect CTV, 03.11.2026 11:00, КГ_откл_ктв_Ермолаев Александр, "
                        + "Георгия Семёнова ул. 4, 78, 8021603078, Кузьменкова Лариса Романовна, , "
                        + "Расширенный КТВ 2?, CTV, Орша 1");

        assertEquals("Орша", task.getCity());
        assertEquals("Георгия Семёнова ул. 4, 78", task.getAddress());
        assertEquals("Расширенный КТВ 2?", task.getTariff());
        assertEquals("CTV", task.getTechnology());
    }

    @Test
    public void prefixVariantsCoverYoAndYeSpellings() {
        assertTrue(SearchText.prefixVariants("Сём").contains("Сём"));
        assertTrue(SearchText.prefixVariants("Сем").contains("Сем"));
    }
}
