import { describe, expect, it } from "@jest/globals";
import { InteractionContext } from "../src/conversation/InteractionContext.js";
import { MusicRecommendationContext } from "../src/media/youtube/MusicRecommendationContext.js";

const recommendationCall = {
  id: "recommendations",
  name: "presentMusicRecommendations",
  input: {
    songs: [
      { title: "Mónaco", artist: "Bad Bunny" },
      { title: "Ojitos Lindos", artist: "Bad Bunny" },
      { title: "La Bachata", artist: "Manuel Turizo" },
      { title: "Luna", artist: "Feid" },
    ],
  },
};

describe("MusicRecommendationContext", () => {
  it("stores bounded structured recommendations without conversation prose", () => {
    const interaction = new InteractionContext();
    const result = new MusicRecommendationContext(interaction).begin(recommendationCall)!;
    expect(result.context).toMatchObject({ domain: "MUSIC" });
    expect(result.context?.options).toHaveLength(4);
    expect(result.context?.options[0]).toMatchObject({ label: "Mónaco", detail: "Bad Bunny", type: "SONG" });
  });

  it.each([
    ["la primera", "Mónaco"],
    ["la segunda", "Ojitos Lindos"],
    ["la tercera", "La Bachata"],
    ["la última", "Luna"],
    ["La de Manuel Turizo", "La Bachata"],
    ["Mónaco", "Mónaco"],
  ])("resolves %s as a selection without playback", (phrase, title) => {
    const context = new MusicRecommendationContext(new InteractionContext());
    context.begin(recommendationCall);
    const result = context.resolve(phrase)?.result!;
    expect(result.reply).toContain(title);
    expect(result.action).toBeUndefined();
    expect(result.context?.selected?.label).toBe(title);
  });

  it.each([
    ["pon la primera", "Mónaco Bad Bunny"],
    ["reproduce la segunda", "Ojitos Lindos Bad Bunny"],
    ["pon Mónaco", "Mónaco Bad Bunny"],
  ])("turns %s into the existing music action", (phrase, query) => {
    const context = new MusicRecommendationContext(new InteractionContext());
    context.begin(recommendationCall);
    expect(context.resolve(phrase)?.result?.action).toMatchObject({ type: "MEDIA_SEARCH_AND_PLAY", query });
  });

  it("uses selectedEntity for ponla", () => {
    const context = new MusicRecommendationContext(new InteractionContext());
    context.begin(recommendationCall);
    context.resolve("la primera");
    expect(context.resolve("ponla")?.result?.action?.query).toBe("Mónaco Bad Bunny");
    expect(context.resolve("esa canción")?.result?.context?.selected?.label).toBe("Mónaco");
  });

  it("keeps selection separate from an explicit search action", () => {
    const context = new MusicRecommendationContext(new InteractionContext());
    context.begin(recommendationCall);
    expect(context.resolve("busca la primera")?.result?.action).toMatchObject({
      type: "MEDIA_SEARCH",
      query: "Mónaco Bad Bunny",
    });
  });

  it("keeps song identity for a conversational description", () => {
    const context = new MusicRecommendationContext(new InteractionContext());
    context.begin(recommendationCall);
    const prompt = context.resolve("Cuéntame sobre Mónaco")?.contextualPrompt;
    expect(prompt).toContain('canción es "Mónaco" de "Bad Bunny"');
  });

  it("expires and then leaves Monaco to normal routing", () => {
    let now = 0;
    const context = new MusicRecommendationContext(new InteractionContext(100, () => now));
    context.begin(recommendationCall);
    now = 101;
    expect(context.resolve("Mónaco")).toBeUndefined();
  });

  it("asks when title or artist matches more than one option", () => {
    const context = new MusicRecommendationContext(new InteractionContext());
    context.begin({
      ...recommendationCall,
      input: { songs: [{ title: "Luna", artist: "A" }, { title: "Luna", artist: "B" }] },
    });
    expect(context.resolve("Luna")?.result).toMatchObject({ awaitingFollowUp: true });
  });
});
