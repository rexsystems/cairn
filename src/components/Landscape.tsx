/** Layered pixel scenery. All assets are bundled for offline launches. */
export function Landscape({ cabin = false }: { cabin?: boolean }) {
  return (
    <div className="landscape" aria-hidden="true">
      <div className="sky" />
      <div className="stars" />
      <div className="sun" />
      <div className="ridge peaks" />
      <div className="ridge hills" />
      <div className="ridge pines" />
      <div className="ridge woods" />
      {cabin && (
        <>
          <div className="grove" />
          <div className="cabin">
            <i />
            <i />
            <i />
          </div>
        </>
      )}
    </div>
  );
}
