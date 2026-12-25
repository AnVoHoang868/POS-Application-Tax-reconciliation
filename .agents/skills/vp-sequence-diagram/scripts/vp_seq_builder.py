# -*- coding: utf-8 -*-
"""Reusable Visual Paradigm Simple XML Sequence Diagram Builder & Exporter.

Produces standalone single-diagram Simple XML files that preserve 100% of arrows,
return lines, self-calls, captions, activations, and combined fragments when
imported via Visual Paradigm GUI (`Project > Import > XML...`) or `ImportXML.bat`.
"""
from __future__ import annotations

import os
import subprocess
import xml.sax.saxutils as sax

VP_SCRIPTS_DIR = r"D:\Program Files\Visual Paradigm CE 17.2\scripts"
DEFAULT_OUT_DIR = r"D:\dowloads\tailieu\nam5\baocaodoan\tuantu_vp\single_xml"


def esc(text: str) -> str:
    return sax.escape(text, {'"': "&quot;", "'": "&apos;"})


class SeqDiagramBuilder:
    """Imperative layout + model builder for a single VP InteractionDiagram."""

    def __init__(self, code: str, name: str, lifelines: list[dict], x_start: int = 100, x_gap: int = 245):
        """Initialize lifelines and horizontal column positions.

        Args:
            code: Unique short prefix per diagram (e.g. 'U1', 'U2'..'U6') to prevent ID
                collisions during incremental VP GUI imports.
            name: Visual Paradigm diagram/frame Name.
            lifelines: List of dicts `{id, name, kind ('actor'|'boundary'|'control'|'entity'), gap_after?}`.
        """
        self.code = code
        self.name = name
        self.lifelines: list[dict] = []
        cur_x = x_start
        for i, ll in enumerate(lifelines):
            cx = ll.get("x", cur_x)
            if ll["kind"] == "actor":
                w = 110 if len(ll["name"]) > 10 else 90
            else:
                w = max(145, min(200, len(ll["name"]) * 8 + 26))
            self.lifelines.append({
                "key": ll["id"],
                "name": ll["name"],
                "kind": ll["kind"],
                "cx": cx,
                "w": w,
                "x": cx - w // 2,
                "acts": [],
                "idx": i,
            })
            cur_x = cx + ll.get("gap_after", x_gap)
        self.ll_map = {ll["key"]: ll for ll in self.lifelines}
        self.messages: list[dict] = []
        self.fragments: list[dict] = []
        self.y = 140
        self.seq_no = 0
        self._id_counter = 0

    def next_id(self, prefix: str) -> str:
        self._id_counter += 1
        return f"{self.code}_{prefix}_{self._id_counter:04d}"

    def step(self, dy: int = 34) -> int:
        self.y += dy
        return self.y

    def begin_act(self, ll_key: str, y1: int | None = None, pad_top: int = 8) -> str:
        act_id = self.next_id("ACTV")
        start_y = (self.y - pad_top) if y1 is None else y1
        self.ll_map[ll_key]["acts"].append([act_id, start_y, start_y + 24])
        return act_id

    def end_act(self, ll_key: str, act_id: str, y2: int | None = None, pad_bot: int = 12) -> None:
        end_y = (self.y + pad_bot) if y2 is None else y2
        for item in self.ll_map[ll_key]["acts"]:
            if item[0] == act_id:
                item[2] = max(item[1] + 22, end_y)
                return

    def msg(
        self,
        src_key: str,
        dst_key: str,
        text: str,
        *,
        ret: bool = False,
        dy: int = 40,
        numbered: bool = True,
        src_act: str | None = None,
        dst_act: str | None = None,
        caption_w: int | None = None,
    ) -> int:
        y = self.y
        if numbered:
            self.seq_no += 1
            num_str = str(self.seq_no)
        else:
            num_str = ""

        src = self.ll_map[src_key]
        dst = self.ll_map[dst_key]
        is_self = src_key == dst_key

        full_label = f"{num_str}: {text}" if num_str else text
        cw = caption_w or max(145, int(len(full_label) * 7.4) + 38)

        if is_self:
            x1 = src["cx"] + 5
            x_loop = x1 + 42
            points = [(x1, y), (x_loop, y), (x_loop, y + 24), (x1, y + 24)]
            cap_x = x_loop + 8
            cap_y = y + 3
            next_dy = max(dy, 52)
        else:
            going_right = dst["cx"] > src["cx"]
            x1 = src["cx"] + (5 if going_right else -5)
            x2 = dst["cx"] + (-5 if going_right else 5)
            points = [(x1, y), (x2, y)]
            mid_x = (x1 + x2) // 2
            cap_x = mid_x - cw // 2
            cap_y = y - 20
            next_dy = dy

        self.messages.append({
            "id": self.next_id("MSGM"),
            "view_id": self.next_id("MSGS"),
            "me_f": self.next_id("MEF"),
            "me_t": self.next_id("MET"),
            "src_key": src_key,
            "dst_key": dst_key,
            "src_act": src_act,
            "dst_act": dst_act,
            "text": text,
            "seq": num_str,
            "ret": ret,
            "is_self": is_self,
            "points": points,
            "cap_x": cap_x,
            "cap_y": cap_y,
            "cap_w": cw,
            "y": y,
        })
        self.y += next_dy
        return y

    def add_fragment(
        self,
        kind: str,
        x1_key: str,
        x2_key: str,
        operands: list[dict],
        pad_left: int = 26,
        pad_right: int = 80,
    ) -> None:
        """Add `loop`, `alt`, or `opt` fragment. Use pad_left >= 26 so VP's tag sits cleanly
        left of the lifeline activation bar and the [guard] text starts right of it."""
        x1 = min(self.ll_map[x1_key]["cx"], self.ll_map[x2_key]["cx"]) - pad_left
        x2 = max(self.ll_map[x1_key]["cx"], self.ll_map[x2_key]["cx"]) + pad_right
        top_y = operands[0]["y1"] - 26
        bot_y = operands[-1]["y2"]
        ops = [
            {
                "id": self.next_id("OPM"),
                "view_id": self.next_id("OPS"),
                "grd_id": self.next_id("GRD"),
                "guard": op["guard"],
                "y": op["y1"],
                "h": op["y2"] - op["y1"],
            }
            for op in operands
        ]
        self.fragments.append({
            "id": self.next_id("CFM"),
            "view_id": self.next_id("CFS"),
            "kind": kind,
            "x": x1,
            "y": top_y,
            "w": x2 - x1,
            "h": bot_y - top_y,
            "ops": ops,
        })

    def total_height(self) -> int:
        return self.y + 55


def render_single_xml(d: SeqDiagramBuilder) -> str:
    """Serialize SeqDiagramBuilder to VP Simple XML with explicit GUI stroke/frame metadata."""
    p = d.code
    lines: list[str] = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f'<Project Author="User" DocumentationType="html" ExportedFromDifferentName="false" ExporterVersion="16.1.1" Name="{esc(d.name)}" UmlVersion="2.x" Xml_structure="simple">',
        "  <ProjectInfo>",
        "    <LogicalView/>",
        "    <ProjectOptions>",
        '      <DiagramOptions DefaultDiagramBackground="rgb(255, 255, 255)" DefaultDisplayAsRobustnessAnalysisIcon="true" DefaultDisplayAsRobustnessAnalysisIconInSequenceDiagram="true" DefaultFontColor="rgb(0, 0, 0)" ShowActivationsInSequenceDiagram="true" ShowMessageName="true" ShowNumberInSequenceDiagram="true"/>',
        "    </ProjectOptions>",
        "  </ProjectInfo>",
        "  <Models>",
        f'    <Stereotype BaseType="InteractionLifeLine" Id="{p}_ST_BOUNDARY" Name="boundary"/>',
        f'    <Stereotype BaseType="InteractionLifeLine" Id="{p}_ST_CONTROL" Name="control"/>',
        f'    <Stereotype BaseType="InteractionLifeLine" Id="{p}_ST_ENTITY" Name="entity"/>',
    ]

    st_id_map = {
        "boundary": f"{p}_ST_BOUNDARY",
        "control": f"{p}_ST_CONTROL",
        "entity": f"{p}_ST_ENTITY",
    }

    lines.append(f'    <Frame Id="{p}_FRM" Name="{esc(d.name)}" Type="sd">')
    lines.append("      <ModelChildren>")
    for ll in d.lifelines:
        ll_id = f'{p}_{ll["key"]}_M'
        ll["model_id"] = ll_id
        ll["view_id"] = f'{p}_{ll["key"]}_S'
        if ll["kind"] == "actor":
            lines.append(f'        <InteractionActor Id="{ll_id}" Name="{esc(ll["name"])}">')
        else:
            lines.append(f'        <InteractionLifeLine Id="{ll_id}" Name="{esc(ll["name"])}">')
            st_id = st_id_map[ll["kind"]]
            lines.append(f'          <Stereotypes><Stereotype Idref="{st_id}" Name="{ll["kind"]}"/></Stereotypes>')
        if ll["acts"]:
            lines.append("          <ModelChildren>")
            for act_id, _, _ in ll["acts"]:
                lines.append(f'            <Activation Id="{act_id}" Name="{act_id}"/>')
            lines.append("          </ModelChildren>")
        lines.append("        </InteractionActor>" if ll["kind"] == "actor" else "        </InteractionLifeLine>")

    for cf in d.fragments:
        lines.append(f'        <CombinedFragment Id="{cf["id"]}" Name="{cf["id"]}" OperatorKind="{cf["kind"]}">')
        lines.append("          <ModelChildren>")
        for op in cf["ops"]:
            lines.append(f'            <InteractionOperand Id="{op["id"]}" Name="{op["id"]}">')
            lines.append("              <Guard>")
            lines.append(f'                <InteractionConstraint Id="{op["grd_id"]}" Constraint="{esc(op["guard"])}"/>')
            lines.append("              </Guard>")
            lines.append("            </InteractionOperand>")
        lines.append("          </ModelChildren>")
        lines.append("        </CombinedFragment>")
    lines.append("      </ModelChildren>")
    lines.append("    </Frame>")

    lines.append(f'    <ModelRelationshipContainer Id="{p}_REL_ROOT" Name="relationships">')
    lines.append("      <ModelChildren>")
    lines.append(f'        <ModelRelationshipContainer Id="{p}_REL_MSG" Name="Message">')
    lines.append("          <ModelChildren>")
    for m in d.messages:
        src_m = d.ll_map[m["src_key"]]["model_id"]
        dst_m = d.ll_map[m["dst_key"]]["model_id"]
        act_attrs = ""
        if m["src_act"]:
            act_attrs += f' FromActivation="{m["src_act"]}"'
        if m["dst_act"]:
            act_attrs += f' ToActivation="{m["dst_act"]}"'
        lines.append(
            f'            <Message Id="{m["id"]}" Name="{esc(m["text"])}" SequenceNumber="{m["seq"]}" Type="Message" '
            f'EndRelationshipFromMetaModelElement="{src_m}" EndRelationshipToMetaModelElement="{dst_m}"{act_attrs}>'
        )
        if m["ret"]:
            lines.append('              <ActionType><ActionTypeReturn Name="Return"/></ActionType>')
        elif m["is_self"]:
            lines.append('              <ActionType><ActionTypeCall Name="Call"/></ActionType>')
        else:
            lines.append('              <ActionType><ActionTypeSend Name="Send"/></ActionType>')
        lines.append(f'              <FromEnd><MessageEnd EndModelElement="{src_m}" Id="{m["me_f"]}"/></FromEnd>')
        lines.append(f'              <ToEnd><MessageEnd EndModelElement="{dst_m}" Id="{m["me_t"]}"/></ToEnd>')
        lines.append(f'              <MasterView><Message Idref="{m["view_id"]}" Name="{esc(m["text"])}"/></MasterView>')
        lines.append("            </Message>")
    lines.append("          </ModelChildren>")
    lines.append("        </ModelRelationshipContainer>")
    lines.append("      </ModelChildren>")
    lines.append("    </ModelRelationshipContainer>")
    lines.append("  </Models>")

    lines.append("  <Diagrams>")
    tot_h = d.total_height()
    lines.append(
        f'    <InteractionDiagram Id="{p}_DG_SEQ" Name="{esc(d.name)}" DisplayLifeLinesAsRobustnessAnalysisIcon="0" '
        f'InteractionLifeLinePresentationOption="0" SequenceNumberHandling="1" SequenceNumbering="1" '
        f'ShowSequenceNumbers="true" ShowMessageName="true" ShowStereotypes="true" ShowActivations="true" '
        f'ShowDiagramFrame="false" ShowMessagesOperationSignature="true" _rootFrame="{p}_FRM">'
    )
    lines.append("      <Connectors>")
    z_msg = 200
    for m in d.messages:
        from_v = f'{m["src_act"]}_S' if m["src_act"] else d.ll_map[m["src_key"]]["view_id"]
        to_v = f'{m["dst_act"]}_S' if m["dst_act"] else d.ll_map[m["dst_key"]]["view_id"]
        lines.append(
            f'        <Message Id="{m["view_id"]}" MetaModelElement="{m["id"]}" Model="{m["id"]}" Name="{esc(m["text"])}" '
            f'From="{from_v}" To="{to_v}" ConnectorStyle="Follow Diagram" ConnectorLabelOrientation="4" '
            f'ConnectorLineJumps="4" PaintThroughLabel="2" FromConnectType="0" ToConnectType="0" '
            f'FromPinType="1" ToPinType="1" UseFromShapeCenter="false" UseToShapeCenter="false" '
            f'Background="rgb(0, 0, 0)" Foreground="rgb(0, 0, 0)" ZOrder="{z_msg}" '
            f'ShowMessageName="1" ShowMessageOperationSignature="0" ShowConnectorName="0" RequestResetCaption="false">'
        )
        z_msg += 2
        lines.append('          <ElementFont Color="rgb(0, 0, 0)" Name="Dialog" Size="11" Style="0"/>')
        lines.append('          <Line Cap="0" Color="rgb(0, 0, 0)" Transparency="0" Weight="1.0"><Stroke/></Line>')
        lines.append(
            f'          <Caption Height="18" Side="FreeMove" Visible="true" Width="{m["cap_w"]}" X="{m["cap_x"]}" Y="{m["cap_y"]}"/>'
        )
        pts = "".join(f'<Point X="{px}" Y="{py}"/>' for px, py in m["points"])
        lines.append(f"          <Points>{pts}</Points>")
        lines.append("        </Message>")
    lines.append("      </Connectors>")

    lines.append("      <Shapes>")
    z_shp = 2
    for ll in d.lifelines:
        tag = "InteractionActor" if ll["kind"] == "actor" else "InteractionLifeLine"
        extra = "" if ll["kind"] == "actor" else ' PresentationOption="4"'
        lines.append(
            f'        <{tag} Id="{ll["view_id"]}" MetaModelElement="{ll["model_id"]}" Model="{ll["model_id"]}" '
            f'Name="{esc(ll["name"])}" ParentFrame="{p}_FRM"{extra} X="{ll["x"]}" Y="40" Width="{ll["w"]}" Height="{tot_h}" ZOrder="{z_shp}">'
        )
        z_shp += 2
        lines.append('          <ElementFont Color="rgb(0, 0, 0)" Name="Dialog" Size="11" Style="0"/>')
        lines.append('          <FillColor Color="rgb(122, 207, 245)" Style="1" Transparency="0" Type="1"/>')
        if ll["acts"]:
            lines.append("          <DiagramElementChildren>")
            for act_id, y1, y2 in ll["acts"]:
                ah = max(22, y2 - y1)
                lines.append(
                    f'            <Activation Id="{act_id}_S" MetaModelElement="{act_id}" Model="{act_id}" '
                    f'X="{ll["cx"] - 5}" Y="{y1}" Width="10" Height="{ah}" ZOrder="{z_shp}">'
                )
                z_shp += 2
                lines.append('              <FillColor Color="rgb(122, 207, 245)" Style="1" Transparency="0" Type="1"/>')
                lines.append("            </Activation>")
            lines.append("          </DiagramElementChildren>")
        lines.append(f"        </{tag}>")

    for cf in d.fragments:
        lines.append(
            f'        <CombinedFragment Id="{cf["view_id"]}" MetaModelElement="{cf["id"]}" Model="{cf["id"]}" '
            f'X="{cf["x"]}" Y="{cf["y"]}" Width="{cf["w"]}" Height="{cf["h"]}" ZOrder="{z_shp}">'
        )
        z_shp += 2
        lines.append('          <ElementFont Color="rgb(0, 0, 0)" Name="Dialog" Size="11" Style="0"/>')
        lines.append("          <DiagramElementChildren>")
        for op in cf["ops"]:
            lines.append(
                f'            <InteractionOperand Id="{op["view_id"]}" MetaModelElement="{op["id"]}" Model="{op["id"]}" '
                f'X="{cf["x"]}" Y="{op["y"]}" Width="{cf["w"]}" Height="{op["h"]}" ZOrder="{z_shp}"/>'
            )
            z_shp += 2
        lines.append("          </DiagramElementChildren>")
        lines.append('          <FillColor Color="rgba(122, 207, 245, 0.0)" Style="1" Transparency="100" Type="1"/>')
        lines.append("        </CombinedFragment>")

    lines.append("      </Shapes>")
    lines.append("    </InteractionDiagram>")
    lines.append("  </Diagrams>")
    lines.append("</Project>")
    return "\n".join(lines)


def write_and_export(
    d: SeqDiagramBuilder,
    xml_filename: str,
    vpp_filename: str,
    png_filename: str,
    out_dir: str = DEFAULT_OUT_DIR,
) -> tuple[str, str, str]:
    """Write XML, import into a clean .vpp, and export diagram PNG for visual QA."""
    os.makedirs(out_dir, exist_ok=True)
    xml_path = os.path.join(out_dir, xml_filename)
    vpp_path = os.path.join(out_dir, vpp_filename)
    png_path = os.path.join(out_dir, png_filename)

    xml_str = render_single_xml(d)
    with open(xml_path, "w", encoding="utf-8") as f:
        f.write(xml_str)

    for fname in os.listdir(out_dir):
        if fname.startswith(vpp_filename) or fname == png_filename:
            os.remove(os.path.join(out_dir, fname))

    import_bat = os.path.join(VP_SCRIPTS_DIR, "ImportXML.bat")
    export_bat = os.path.join(VP_SCRIPTS_DIR, "ExportDiagramImage.bat")
    subprocess.run([import_bat, "-project", vpp_path, "-file", xml_path], cwd=VP_SCRIPTS_DIR, check=True)
    subprocess.run(
        [export_bat, "-project", vpp_path, "-out", png_path, "-type", "png", "-diagram", d.name],
        cwd=VP_SCRIPTS_DIR,
        check=True,
    )
    for fname in os.listdir(out_dir):
        if ".bak_" in fname:
            os.remove(os.path.join(out_dir, fname))

    return xml_path, vpp_path, png_path
