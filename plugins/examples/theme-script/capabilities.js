/** 现有主题接口组合示例；作为工程的 CommonJS 入口使用，不依赖外部素材。 */
module.exports = {
    apiVersion: 1,
    render(context) {
        const base = context.appearance;
        const dark = context.mode === "dark";
        const accent = dark ? "#FFB9ABFF" : "#FF5C3F9A";
        const ink = dark ? "#FFF0ECFF" : "#FF2B203D";
        return {
            ...base,
            apiVersion: 1,
            surfaces: {
                ...base.surfaces,
                // 页面背景与按钮外观分别声明，不会改变原生页面布局或发送动作。
                "page.packages": {
                    fillGradient: {
                        type: "linear",
                        start: { x: 0, y: 0 },
                        end: { x: 1, y: 1 },
                        stops: [
                            { offset: 0, color: dark ? "#FF181425" : "#FFF4EDFF" },
                            { offset: 1, color: dark ? "#FF102C2A" : "#FFE0F5ED" }
                        ]
                    }
                },
                "composer.send": {
                    fillColor: accent,
                    contentColor: dark ? "#FF241348" : "#FFFFFFFF",
                    shape: { type: "rounded", radius: 16 },
                    padding: { start: 4, top: 4, end: 4, bottom: 4 },
                    transition: { durationMillis: 180 },
                    ripple: { enabled: true },
                    states: { pressed: { opacity: 0.78 }, disabled: { opacity: 0.4 } }
                },
                input: {
                    ...base.surfaces?.input,
                    placeholder: "写下想聊的内容…"
                }
            },
            textStyles: {
                ...base.textStyles,
                "chat.title": {
                    ...base.textStyles?.["chat.title"],
                    color: ink,
                    weight: 600
                },
                "package.name": {
                    ...base.textStyles?.["package.name"],
                    color: accent,
                    weight: 600
                }
            }
        };
    }
};
