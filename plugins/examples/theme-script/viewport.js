/** 根据宿主只读环境调整现有外观，保留工程中未覆盖的目标。 */
module.exports = {
  apiVersion: 1,
  render(context) {
    const viewport = context.viewport;
    const base = context.appearance;
    const compact = viewport.widthSizeClass === "compact";
    const expanded = viewport.widthSizeClass === "expanded";
    const inset = compact ? 4 : expanded ? 12 : 8;
    const height = viewport.heightDp < 400 ? 44 : viewport.fontScale > 1.2 ? 64 : 52;
    // 一像素边框换算为 dp，避免把像素密度或系统字号当成主题输出修改。
    const strokeWidth = Math.min(16, 1 / viewport.density);
    const composer = base.surfaces.composer;
    return {
      ...base,
      surfaces: {
        ...base.surfaces,
        composer: {
          ...composer,
          padding: { start: inset, top: 4, end: inset, bottom: 4 },
          minHeight: height,
          strokeColor: context.colors.outline,
          strokeWidth
        },
        input: {
          ...base.surfaces.input,
          // 示例占位提示可直观看到布局环境；使用空输入框查看。
          placeholder: Math.round(viewport.widthDp) + " × " + Math.round(viewport.heightDp) + " dp · " +
            viewport.widthSizeClass + " · density " + viewport.density + " · fontScale " + viewport.fontScale
        }
      }
    };
  }
};