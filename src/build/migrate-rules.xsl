<?xml version="1.0" encoding="UTF-8"?>
<!--
  One-off migration of the old JSON validation rules (the files of config/model/rules/) into
  the patterns model, as rule views (template = rule, see rules.xsl and rules.md). Run by
  "mvn package -Dmigrate.rules" (pom.xml, execution migrate-rules):

    * each rule becomes a view in the Views > "Validation rules" folder, named after its
      "reason" (made unique), with its "description" as documentation;
    * rules identical but for their "diagramType" (e.g. the Default names rule repeated in
      every file) become one rule listing all their diagram types; a rule covering every
      diagram type of diagram-types.json gets no diagramType (it applies to every type);
    * {source} and {target} are drawn with the rule's first type (a typical one for a group,
      e.g. Business Process for $BusinessElements$), linked by its first relationship that
      ArchiMate allows between them (else an association); elementType, targetElementType
      and connectionType are set when the rule covers more than what is drawn;
    * properties become conditions on {source}, {target} and the relationship ([..., null]
      becomes "..., default"; values are compared ignoring case, as in patterns); a property
      read "realizedBy" another type becomes a {realizer} element realizing the end;
    * the checks (requiredProperties, requiredLink, realName, count/min/max) and the fix become
      the view's properties.

  Writes the new model to $out and, as the transformation's result, "model.path=<path>" (the
  patterns model's file, which the build then replaces after keeping a copy).

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config"
      exclude-result-prefixes="#all">

   <xsl:include href="errors.xsl"/>
   <xsl:include href="types-common.xsl"/>
   <xsl:include href="diagram-types-common.xsl"/>
   <xsl:output method="text" encoding="UTF-8"/>

   <!-- The old rules folder (a URL ending in /) and its file names, separated by "/" -->
   <xsl:param name="rulesDir" as="xs:string" required="yes"/>
   <xsl:param name="rulesFiles" as="xs:string" required="yes"/>
   <!-- config/model/patterns/patterns.json (a URL): names the patterns model -->
   <xsl:param name="config" as="xs:string" required="yes"/>
   <xsl:param name="diagramTypesFile" as="xs:string" required="yes"/>
   <!-- src/archi/relationships.xml and its key letters: which relationships ArchiMate allows -->
   <xsl:param name="relationshipsFile" as="xs:string" required="yes"/>
   <xsl:param name="keysFile" as="xs:string" required="yes"/>
   <!-- Where the migrated model is written (a URL) -->
   <xsl:param name="out" as="xs:string" required="yes"/>

   <xsl:variable name="diagramTypes" select="f:diagramTypes($diagramTypesFile)"/>
   <xsl:variable name="allowed" select="doc($relationshipsFile)"/>
   <xsl:variable name="keys" select="doc($keysFile)"/>
   <!-- a stamp keeping the new ids apart from the model's -->
   <xsl:variable name="stamp" select="format-dateTime(current-dateTime(), '[Y0001][M01][D01][H01][m01][s01]')"/>

   <!-- A typical element of each group, drawn for a rule about the whole group -->
   <xsl:variable name="typical" select="map {
      '$BusinessElements$': 'BusinessProcess', '$ApplicationElements$': 'ApplicationComponent',
      '$TechnologyElements$': 'Node', '$PhysicalElements$': 'Equipment', '$StrategyElements$': 'Capability',
      '$MotivationElements$': 'Goal', '$ImplementationMigrationElements$': 'WorkPackage', '$OtherElements$': 'Location' }"/>

   <!-- The first item of an elementType value (a name, a group, "any" or an array of them) -->
   <xsl:function name="f:first" as="xs:string">
      <xsl:param name="value"/>
      <xsl:variable name="raw" select="normalize-space(string(if ($value instance of array(*)) then $value(1) else $value))"/>
      <xsl:sequence select="$raw"/>
   </xsl:function>

   <!-- The element type drawn for an elementType value -->
   <xsl:function name="f:drawType" as="xs:string">
      <xsl:param name="value"/>
      <xsl:variable name="raw" select="f:first($value)"/>
      <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || f:pascal($raw) || '$'"/>
      <xsl:sequence select="if (lower-case($raw) = 'any') then 'ApplicationComponent'
            else if (map:contains($typical, $group)) then $typical($group)
            else f:pascal($raw)"/>
   </xsl:function>

   <!-- Whether the value is exactly one element type (so drawing it says it all) -->
   <xsl:function name="f:single" as="xs:boolean">
      <xsl:param name="value"/>
      <xsl:variable name="items" select="if ($value instance of array(*)) then $value?* else $value"/>
      <xsl:sequence select="count($items) = 1 and not(starts-with(normalize-space(string($items)), '$')) and lower-case(normalize-space(string($items))) != 'any'"/>
   </xsl:function>

   <!-- An elementType value as a rule property: "any", "$BusinessElements$", "application-component, node" -->
   <xsl:function name="f:typesText" as="xs:string">
      <xsl:param name="value"/>
      <xsl:sequence select="string-join(for $v in (if ($value instance of array(*)) then $value?* else $value) return normalize-space(string($v)), ', ')"/>
   </xsl:function>

   <!-- A relationship name as rules write it: TriggeringRelationship -> triggering -->
   <xsl:function name="f:short" as="xs:string">
      <xsl:param name="type" as="xs:string"/>
      <xsl:sequence select="lower-case(substring-before($type, 'Relationship'))"/>
   </xsl:function>

   <!-- Whether ArchiMate allows the relationship from source to target -->
   <xsl:function name="f:valid" as="xs:boolean">
      <xsl:param name="source" as="xs:string"/>
      <xsl:param name="relationship" as="xs:string"/>
      <xsl:param name="target" as="xs:string"/>
      <xsl:variable name="letter" select="$keys//key[@relationship = $relationship]/@char"/>
      <xsl:variable name="letters" select="string($allowed//source[@concept = $source]/target[@concept = $target]/@relations)"/>
      <xsl:sequence select="exists($letter) and contains($letters, $letter)"/>
   </xsl:function>

   <!-- A property value: a text, null ("default") or an array of them -->
   <xsl:function name="f:value" as="xs:string">
      <xsl:param name="value"/>
      <xsl:sequence select="if ($value instance of array(*))
            then string-join(for $i in 1 to array:size($value) return (if (empty($value($i))) then 'default' else string($value($i))), ', ')
            else if (empty($value)) then 'default' else string($value)"/>
   </xsl:function>

   <!-- The folder type of an element type in an Archi model -->
   <xsl:function name="f:folder" as="xs:string">
      <xsl:param name="type" as="xs:string"/>
      <xsl:sequence select="if ($type = $groups('$BusinessElements$')) then 'business'
            else if ($type = $groups('$ApplicationElements$')) then 'application'
            else if ($type = ($groups('$TechnologyElements$'), $groups('$PhysicalElements$'))) then 'technology'
            else if ($type = $groups('$StrategyElements$')) then 'strategy'
            else if ($type = $groups('$MotivationElements$')) then 'motivation'
            else if ($type = $groups('$ImplementationMigrationElements$')) then 'implementation_migration'
            else 'other'"/>
   </xsl:function>

   <xsl:template match="/">
      <!-- the patterns model, resolved as patterns.xsl does -->
      <xsl:variable name="json" select="cfg:json($config)"/>
      <xsl:variable name="file" select="normalize-space($json?('archimate.model'))"/>
      <xsl:variable name="parts" select="tokenize(replace($file, '\\', '/'), '/')"/>
      <xsl:variable name="relative" select="string-join(for $i in 1 to count($parts) return
            if ($i = 1 and matches($parts[1], '^[A-Za-z]:$')) then $parts[1] else encode-for-uri($parts[$i]), '/')"/>
      <xsl:variable name="url" select="if (matches($file, '^(/|[A-Za-z]:[\\/])')) then 'file:' || (if (starts-with($file, '/')) then '' else '/') || $relative else resolve-uri($relative, $config)"/>
      <xsl:if test="not(doc-available($url))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">Migrating the rules: the patterns model <xsl:value-of select="$file"/> can't be read as a plain XML Archi model. Open it in Archi, run Archi Toolbox > Remove images from project..., save it and build again with -Dmigrate.rules.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="model" select="doc($url)"/>

      <!-- every rule of every file, with its diagram types -->
      <xsl:variable name="files" select="sort(tokenize($rulesFiles, '/')[ends-with(lower-case(.), '.json')], (), function($f) { lower-case($f) })"/>
      <xsl:variable name="all" as="map(*)*">
         <xsl:for-each select="$files">
            <xsl:variable name="rules" select="cfg:json(resolve-uri(encode-for-uri(.), $rulesDir))"/>
            <xsl:if test="not($rules instance of array(*))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">rules/<xsl:value-of select="."/>: the file must be an array of rules.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:sequence select="$rules?*[. instance of map(*)]"/>
         </xsl:for-each>
      </xsl:variable>
      <!-- identical rules but for diagramType and description are one rule -->
      <xsl:variable name="merged" as="map(*)*">
         <xsl:for-each-group select="$all" group-by="serialize(map:remove(map:remove(., 'diagramType'), 'description'), map { 'method': 'json' })">
            <xsl:variable name="types" select="distinct-values(for $r in current-group() return for $t in $r?diagramType?* return f:typeName($t, 'rules: diagramType', $diagramTypes))"/>
            <xsl:sequence select="map:put(map:put(current-group()[1], 'diagramType', array { $types }), 'description',
                  string-join(distinct-values(for $r in current-group() return normalize-space(string($r?description))[. != '']), ' '))"/>
         </xsl:for-each-group>
      </xsl:variable>
      <xsl:variable name="taken" select="for $n in $model//element[property[lower-case(@key) = 'template']]/@name return lower-case(normalize-space($n))"/>

      <xsl:variable name="built" as="element()*">
         <xsl:for-each select="$merged">
            <xsl:variable name="n" select="position()"/>
            <xsl:variable name="base" select="normalize-space(if (normalize-space(string(.?reason)) != '') then string(.?reason) else
                  if (map:contains(., 'count')) then 'Count of ' || f:typesText(.?count)
                  else f:typesText(.?elementType) || (if (exists(.?connectionType)) then ' to ' || f:typesText(.?targetElementType) else ''))"/>
            <xsl:variable name="earlier" select="for $m in $merged[position() lt $n] return lower-case(normalize-space(string($m?reason)))"/>
            <xsl:variable name="same" select="count($earlier[. = lower-case($base)]) + count($taken[. = lower-case($base)])"/>
            <xsl:call-template name="rule-view">
               <xsl:with-param name="rule" select="."/>
               <xsl:with-param name="name" select="if ($same = 0) then $base else $base || ' (' || ($same + 1) || ')'"/>
               <xsl:with-param name="id" select="'id-rule-' || $stamp || '-' || $n"/>
            </xsl:call-template>
         </xsl:for-each>
      </xsl:variable>

      <xsl:result-document href="{$out}" method="xml" encoding="UTF-8" indent="no">
         <xsl:apply-templates select="$model" mode="add">
            <xsl:with-param name="built" select="$built" tunnel="yes"/>
         </xsl:apply-templates>
      </xsl:result-document>
      <xsl:message>Migrating the rules: <xsl:value-of select="count($all)"/> rules from <xsl:value-of select="count($files)"/> file(s) of model/rules/ become <xsl:value-of select="count($merged)"/> rule views in <xsl:value-of select="$file"/> (Views, folder Validation rules).</xsl:message>
      <xsl:value-of select="'model.path=' || replace(replace(replace($url, '^file:/+([A-Za-z]:)', '$1'), '^file:/*', '/'), '%20', ' ')"/>
   </xsl:template>

   <!--
     The view of one rule (in <view>), and the elements (<element folder="business">) and
     relationships (<relationship>) it draws.
   -->
   <xsl:template name="rule-view" as="element()*">
      <xsl:param name="rule" as="map(*)"/>
      <xsl:param name="name" as="xs:string"/>
      <xsl:param name="id" as="xs:string"/>
      <xsl:variable name="isView" select="map:contains($rule, 'count')"/>
      <xsl:variable name="isConnection" select="not($isView) and map:contains($rule, 'connectionType')"/>
      <xsl:variable name="sourceValue" select="if ($isView) then $rule?count else $rule?elementType"/>
      <xsl:variable name="sourceType" select="f:drawType($sourceValue)"/>
      <xsl:variable name="targetType" select="if ($isConnection) then f:drawType($rule?targetElementType) else ''"/>

      <!-- the relationship drawn, and whether connectionType is needed besides it -->
      <xsl:variable name="ruleRelationships" select="if ($isConnection) then f:relationships($rule?connectionType, $name) else ()"/>
      <xsl:variable name="drawnRelationship" select="if (not($isConnection)) then ''
            else if ($rule?connectionType instance of xs:string and lower-case(normalize-space($rule?connectionType)) = 'any') then 'AssociationRelationship'
            else (($ruleRelationships)[f:valid($sourceType, ., $targetType)], 'AssociationRelationship')[1]"/>
      <xsl:variable name="connectionText" select="if (not($isConnection)) then ''
            else if (count($ruleRelationships) = 1 and $ruleRelationships = $drawnRelationship) then ''
            else if ($rule?connectionType instance of xs:string and lower-case(normalize-space($rule?connectionType)) = 'any') then 'any'
            else if ($rule?connectionType instance of map(*)) then 'any except ' || string-join(for $r in f:relationships($rule?connectionType?except, $name) return f:short($r), ', ')
            else string-join(for $r in $ruleRelationships return f:short($r), ', ')"/>

      <!-- properties read from realizers: a {realizer} per end -->
      <xsl:variable name="sourceProperties" select="$rule?elementProperties?*"/>
      <xsl:variable name="targetProperties" select="$rule?targetProperties?*"/>

      <element folder="{f:folder($sourceType)}" xsi:type="archimate:{$sourceType}" name="{{source}}" id="{$id}-s">
         <xsl:for-each select="$sourceProperties[empty(?realizedBy)]">
            <property key="{normalize-space(?key)}" value="{f:value(?value)}"/>
         </xsl:for-each>
      </element>
      <xsl:if test="$isConnection">
         <element folder="{f:folder($targetType)}" xsi:type="archimate:{$targetType}" name="{{target}}" id="{$id}-t">
            <xsl:for-each select="$targetProperties[empty(?realizedBy)]">
               <property key="{normalize-space(?key)}" value="{f:value(?value)}"/>
            </xsl:for-each>
         </element>
         <relationship xsi:type="archimate:{$drawnRelationship}" id="{$id}-r" source="{$id}-s" target="{$id}-t">
            <xsl:for-each select="$rule?connectionProperties?*">
               <property key="{normalize-space(?key)}" value="{f:value(?value)}"/>
            </xsl:for-each>
         </relationship>
      </xsl:if>
      <xsl:for-each select="('s', 't')">
         <xsl:variable name="end" select="."/>
         <xsl:variable name="realized" select="(if ($end = 's') then $sourceProperties else $targetProperties)[exists(?realizedBy)]"/>
         <xsl:if test="exists($realized)">
            <xsl:variable name="realizerType" select="f:drawType($realized[1]?realizedBy)"/>
            <element folder="{f:folder($realizerType)}" xsi:type="archimate:{$realizerType}" name="{{realizer}}" id="{$id}-{$end}z">
               <xsl:for-each select="$realized">
                  <property key="{normalize-space(?key)}" value="{f:value(?value)}"/>
               </xsl:for-each>
            </element>
            <relationship xsi:type="archimate:RealizationRelationship" id="{$id}-{$end}zr" source="{$id}-{$end}z" target="{$id}-{$end}"/>
         </xsl:if>
      </xsl:for-each>

      <view>
         <element xsi:type="archimate:ArchimateDiagramModel" name="{$name}" id="{$id}">
            <property key="template" value="rule"/>
            <property key="severity" value="{lower-case(normalize-space(string(($rule?severity, 'error')[1])))}"/>
            <xsl:if test="array:size($rule?diagramType) gt 0 and array:size($rule?diagramType) lt count($diagramTypes)">
               <property key="diagramType" value="{string-join($rule?diagramType?*, ', ')}"/>
            </xsl:if>
            <xsl:if test="not(f:single($sourceValue))">
               <property key="elementType" value="{f:typesText($sourceValue)}"/>
            </xsl:if>
            <xsl:if test="$isConnection and not(f:single($rule?targetElementType))">
               <property key="targetElementType" value="{f:typesText($rule?targetElementType)}"/>
            </xsl:if>
            <xsl:if test="$connectionText != ''">
               <property key="connectionType" value="{$connectionText}"/>
            </xsl:if>
            <xsl:if test="exists($rule?requiredProperties)">
               <property key="requiredProperties" value="{string-join($rule?requiredProperties?*, ', ')}"/>
            </xsl:if>
            <xsl:if test="exists($rule?requiredLink)">
               <property key="requiredLink.connectionType" value="{if ($rule?requiredLink?connectionType instance of map(*)) then 'any except ' || string-join($rule?requiredLink?connectionType?except?*, ', ') else f:typesText($rule?requiredLink?connectionType)}"/>
               <property key="requiredLink.elementType" value="{f:typesText($rule?requiredLink?elementType)}"/>
            </xsl:if>
            <xsl:if test="$rule?realName = true()">
               <property key="realName" value="true"/>
            </xsl:if>
            <xsl:if test="exists($rule?min)"><property key="min" value="{$rule?min}"/></xsl:if>
            <xsl:if test="exists($rule?max)"><property key="max" value="{$rule?max}"/></xsl:if>
            <xsl:variable name="fix" select="$rule?fix"/>
            <xsl:if test="$fix instance of map(*)">
               <xsl:variable name="type" select="replace(lower-case(normalize-space($fix?type)), '[\s_]+', '-')"/>
               <property key="fix" value="{$type}"/>
               <xsl:if test="exists($fix?element)"><property key="fix.element" value="{$fix?element}"/></xsl:if>
               <xsl:if test="exists($fix?key)"><property key="fix.key" value="{$fix?key}"/></xsl:if>
               <xsl:if test="exists($fix?value)"><property key="fix.value" value="{$fix?value}"/></xsl:if>
               <xsl:if test="exists($fix?relationship)"><property key="fix.relationship" value="{f:short(f:relationship($fix?relationship, $name))}"/></xsl:if>
               <xsl:if test="exists($fix?elementType)"><property key="fix.elementType" value="{$fix?elementType}"/></xsl:if>
               <xsl:if test="exists($fix?object)">
                  <property key="fix.name" value="{$fix?object?name}"/>
                  <property key="fix.elementType" value="{$fix?object?elementType}"/>
                  <xsl:if test="exists($fix?object?source)"><property key="fix.source" value="{f:short(f:relationship($fix?object?source, $name))}"/></xsl:if>
                  <xsl:if test="exists($fix?object?target)"><property key="fix.target" value="{f:short(f:relationship($fix?object?target, $name))}"/></xsl:if>
               </xsl:if>
            </xsl:if>
            <documentation><xsl:value-of select="normalize-space(string($rule?description))"/></documentation>
            <child xsi:type="archimate:DiagramObject" id="{$id}-ds" archimateElement="{$id}-s" fillColor="#1B5E20" fontColor="#FFFFFF">
               <xsl:if test="exists($sourceProperties[exists(?realizedBy)])">
                  <xsl:attribute name="targetConnections" select="$id || '-cszr'"/>
               </xsl:if>
               <bounds x="48" y="48" width="160" height="60"/>
               <xsl:if test="$isConnection">
                  <sourceConnection xsi:type="archimate:Connection" id="{$id}-c" source="{$id}-ds" target="{$id}-dt" archimateRelationship="{$id}-r" lineColor="#c62828" lineWidth="2"/>
               </xsl:if>
            </child>
            <xsl:if test="$isConnection">
               <child xsi:type="archimate:DiagramObject" id="{$id}-dt" targetConnections="{string-join(($id || '-c', if (exists($targetProperties[exists(?realizedBy)])) then $id || '-ctzr' else ()), ' ')}" archimateElement="{$id}-t" fillColor="#C62828" fontColor="#FFFFFF">
                  <bounds x="408" y="48" width="160" height="60"/>
               </child>
            </xsl:if>
            <xsl:for-each select="('s', 't')">
               <xsl:variable name="end" select="."/>
               <xsl:if test="exists((if ($end = 's') then $sourceProperties else $targetProperties)[exists(?realizedBy)])">
                  <child xsi:type="archimate:DiagramObject" id="{$id}-d{$end}z" archimateElement="{$id}-{$end}z">
                     <bounds x="{if ($end = 's') then 48 else 408}" y="188" width="160" height="60"/>
                     <sourceConnection xsi:type="archimate:Connection" id="{$id}-c{$end}zr" source="{$id}-d{$end}z" target="{$id}-d{$end}" archimateRelationship="{$id}-{$end}zr"/>
                  </child>
               </xsl:if>
            </xsl:for-each>
         </element>
      </view>
   </xsl:template>

   <!-- The model, copied, with the new elements, relationships and views added to their folders -->
   <xsl:mode name="add" on-no-match="shallow-copy"/>
   <xsl:template match="/*/folder[@type]" mode="add">
      <xsl:param name="built" tunnel="yes"/>
      <xsl:variable name="type" select="string(@type)"/>
      <xsl:copy>
         <xsl:apply-templates select="@* | node()" mode="add"/>
         <xsl:for-each select="$built/self::element[@folder = $type]">
            <element>
               <xsl:copy-of select="@* except @folder, node()"/>
            </element>
         </xsl:for-each>
         <xsl:if test="$type = 'relations'">
            <xsl:for-each select="$built/self::relationship">
               <element>
                  <xsl:copy-of select="@*, node()"/>
               </element>
            </xsl:for-each>
         </xsl:if>
         <xsl:if test="$type = 'diagrams' and exists($built/self::view)">
            <folder name="Validation rules" id="id-rules-folder-{$stamp}">
               <xsl:copy-of select="$built/self::view/*"/>
            </folder>
         </xsl:if>
      </xsl:copy>
   </xsl:template>
</xsl:stylesheet>
