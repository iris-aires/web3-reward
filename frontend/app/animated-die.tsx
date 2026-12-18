const facePips = [
  [5],
  [1, 9],
  [1, 5, 9],
  [1, 3, 7, 9],
  [1, 3, 5, 7, 9],
  [1, 3, 4, 6, 7, 9],
];

export function AnimatedDie({ point, rolling }: { point: number; rolling: boolean }) {
  return (
    <div className="dice-scene" aria-hidden="true">
      <div className="dice-shadow" />
      <div className="dice-view">
        <div className="dice-motion" data-rolling={rolling}>
          <div className="dice-cube" data-point={point}>
            {facePips.map((pips, index) => (
              <div className="dice-face" data-face={index + 1} key={index}>
                {pips.map((pip) => (
                  <span
                    className="dice-pip"
                    key={pip}
                    style={{ gridArea: `${Math.ceil(pip / 3)} / ${((pip - 1) % 3) + 1}` }}
                  />
                ))}
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
