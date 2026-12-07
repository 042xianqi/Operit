"use strict";

/** @type {import("./oktheme").ThemeScript["message"]} */
const message = {
    textDecorators({ mode }) {
        const dialogue = /“[^”\r\n]+”|「[^」\r\n]+」|"[^"\r\n]+"/;
        const color = mode === "dark" ? "#90CAF9" : "#1B4A8D";
        return [
            { name: "user_dialogue", type: "userMessage", match: dialogue, style: { color } },
            {
                name: "ai_aside",
                type: "aiMessage",
                match: { markdown: "emphasis" },
                style: { fontStyle: "italic", color: mode === "dark" ? "#D8B4FE" : "#6B307D" },
            },
            {
                name: "ai_dialogue",
                type: "aiMessage",
                match: dialogue,
                style: { color, weight: 600 },
                priority: 10,
            },
        ];
    },
};

/** @type {import("./oktheme").ThemeScript} */
const theme = {
    apiVersion: 1,
    render(context) {
        return context.appearance;
    },
    message,
};

module.exports = theme;
