import { coreCall } from "./core";

self.onmessage = ({ data }) => {
  self.postMessage(coreCall("story_plan", data));
};
