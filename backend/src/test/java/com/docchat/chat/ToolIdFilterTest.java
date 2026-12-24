package com.docchat.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import reactor.core.publisher.Flux;

class ToolIdFilterTest {

    @Test
    void removesAnIdHoweverItIsSplit() {
        String leaked = "id=call_0szw5540\nI could not find it.";
        assertThat(filter(leaked)).isEqualTo("I could not find it.");
        assertThat(filter(leaked.split(""))).isEqualTo("I could not find it.");
        assertThat(filter("", "id=", "call_0szw", "5540\n", "I could not find it.")).isEqualTo("I could not find it.");
        assertThat(filter("id=call_0szw5540")).isEmpty();
        assertThat(filter("id:eol\nSoup is on Tuesdays [1].".split(""))).isEqualTo("Soup is on Tuesdays [1].");
    }

    @Test
    void leavesEveryOtherAnswerAlone() {
        for (String answer : new String[] {
                "14 days [1]\n", "id", "id=7 is the desk", "id: 7\nis the desk", "id:7", "ideas\nand more", "I see id=call_1 in the file"}) {
            assertThat(filter(answer)).isEqualTo(answer);
            assertThat(filter(answer.split(""))).isEqualTo(answer);
        }
    }

    private static String filter(String... pieces) {
        return String.join("", ToolIdFilter.apply(Flux.just(pieces)).collectList().block());
    }
}
