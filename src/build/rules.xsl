<?xml version="1.0" encoding="UTF-8"?>
<!--
  The validation rules of the patterns model (the "pattern project"). Included by
  patterns.xsl, which reads the model: each view or grouping with the property
  template = rule is one rule, named after it, and the "rule" template below turns it into a
  <rule> element. patterns.xsl then writes every rule into rules.json (f:rulesJson), which
  the plugin reads at runtime. See rules.md.

  What is drawn is the rule:
    * {source} and {target} with a relationship from {source} to {target}: a connection rule.
      The connection drawn is what breaks the rule. The types are the drawn ones, unless the
      rule's elementType, targetElementType or connectionType properties widen them.
    * {source} alone: an element rule (requiredProperties, requiredLink.*, realName or a
      change-type fix), or, with min and/or max, a view rule counting the {source} elements.
    * Properties of {source}, {target} and the drawn relationship are conditions: what the
      source, the target or the relationship must have for the rule to apply, written as in
      patterns (case ignored, "a, b" = any of them, "default" = no value). The rule's
      source.<key>, target.<key> and relationship.<key> properties are conditions too.
    * An element named {realizer} realizing {source} or {target}: its properties are
      conditions read from the elements of its type that realize that end (a service judged
      by its component).
    * Anything else drawn is illustration only.

  The rule's own properties: severity (error, warning or info), diagramType (comma list of
  diagram types of diagram-types.json; none = every type), active (false: listed, not
  checked), link (a URL, or "label | URL"; several allowed), and the fix: fix (remove,
  update-property, update-relationship, create-object, change-type) with fix.element,
  fix.key, fix.value, fix.relationship, fix.name, fix.elementType, fix.source, fix.target.
  The rule's documentation is its explanation, shown in Archi.

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:fn="http://www.w3.org/2005/xpath-functions"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all">

   <!-- f:elementTypes, f:elementType, f:relationships, f:relationship: Archi's names, groups and "any" -->
   <xsl:include href="types-common.xsl"/>

   <!-- The rule properties the build knows (lower case); source.*, target.* and relationship.* are conditions -->
   <xsl:variable name="ruleKeys" select="('template', 'status', 'severity', 'diagramtype', 'active', 'link', 'elementtype', 'targetelementtype',
         'connectiontype', 'requiredproperties', 'requiredlink.connectiontype', 'requiredlink.elementtype', 'realname', 'min', 'max',
         'fix', 'fix.element', 'fix.key', 'fix.value', 'fix.relationship', 'fix.name', 'fix.elementtype', 'fix.source', 'fix.target')"/>

   <!-- "a, b , c" -> ('a', 'b', 'c') -->
   <xsl:function name="f:list" as="xs:string*">
      <xsl:param name="value"/>
      <xsl:sequence select="for $v in tokenize(string($value), ',') return normalize-space($v)[. != '']"/>
   </xsl:function>

   <!-- The value of the rule's property (key in lower case), or () -->
   <xsl:function name="f:prop" as="xs:string?">
      <xsl:param name="owner" as="element()"/>
      <xsl:param name="key" as="xs:string"/>
      <xsl:sequence select="$owner/property[lower-case(normalize-space(@key)) = $key][1]/normalize-space(@value)"/>
   </xsl:function>

   <!-- A whole number, 0 or more, or () -->
   <xsl:function name="f:count" as="xs:integer?">
      <xsl:param name="value" as="xs:string?"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:if test="exists($value)">
         <xsl:if test="not($value castable as xs:integer) or xs:integer($value) lt 0">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> must be a whole number, 0 or more (e.g. 9); it is "<xsl:value-of select="$value"/>".</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:sequence select="xs:integer($value)"/>
      </xsl:if>
   </xsl:function>

   <!-- true / false (yes / no), or the default when not given -->
   <xsl:function name="f:boolean" as="xs:boolean">
      <xsl:param name="value" as="xs:string?"/>
      <xsl:param name="default" as="xs:boolean"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="v" select="lower-case(normalize-space(string($value)))"/>
      <xsl:choose>
         <xsl:when test="empty($value) or $v = ''"><xsl:sequence select="$default"/></xsl:when>
         <xsl:when test="$v = ('true', 'yes', 'on')"><xsl:sequence select="true()"/></xsl:when>
         <xsl:when test="$v = ('false', 'no', 'off')"><xsl:sequence select="false()"/></xsl:when>
         <xsl:otherwise>
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> must be true or false; it is "<xsl:value-of select="$value"/>".</xsl:with-param></xsl:call-template>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- connectionType written on a rule: "any", "any except flow, serving", or "flow, serving" -->
   <xsl:function name="f:connectionTypes" as="xs:string+">
      <xsl:param name="value" as="xs:string"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="v" select="normalize-space($value)"/>
      <xsl:choose>
         <xsl:when test="matches($v, '^any\s+except(\s|:|$)', 'i')">
            <xsl:sequence select="f:relationships(map { 'except': array { f:list(replace($v, '^any\s+except\s*:?', '', 'i')) } }, $where)"/>
         </xsl:when>
         <xsl:when test="lower-case($v) = 'any'">
            <xsl:sequence select="f:relationships('any', $where)"/>
         </xsl:when>
         <xsl:otherwise>
            <xsl:sequence select="f:relationships(array { f:list($v) }, $where)"/>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!--
     One rule. root: the view, or the grouping's figure, whose contents make it. owner: what
     has the "template" property (the view, or the Grouping element). Writes a <rule> element
     (see f:ruleJson for what rules.json gets).
   -->
   <xsl:template name="rule">
      <xsl:param name="root" as="element()"/>
      <xsl:param name="name" as="xs:string"/>
      <xsl:param name="owner" as="element()"/>
      <xsl:param name="view" as="element()"/>
      <xsl:param name="scope" as="xs:string"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:param name="diagramTypes" as="map(*)*"/>
      <xsl:variable name="model" select="root($root)"/>
      <xsl:variable name="what" select="$where || ' (a validation rule)'"/>

      <!-- the rule's own properties: known keys only, so a typo is caught -->
      <xsl:variable name="props" select="$owner/property[normalize-space(@key) != '']"/>
      <xsl:for-each select="$props">
         <xsl:variable name="k" select="lower-case(normalize-space(@key))"/>
         <xsl:if test="not($k = $ruleKeys) and not(matches($k, '^(source|target|relationship)\..+'))">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> has the property "<xsl:value-of select="normalize-space(@key)"/>", which a rule doesn't have. Use severity, diagramType, active, link, elementType, targetElementType, connectionType, requiredProperties, requiredLink.connectionType, requiredLink.elementType, realName, min, max, fix (with fix.element, fix.key, fix.value, fix.relationship, fix.name, fix.elementType, fix.source, fix.target), or source.&lt;property&gt;, target.&lt;property&gt; and relationship.&lt;property&gt; for conditions. In Archi, right-click the rule > Rule properties... sets them for you.</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:if test="count($props[lower-case(normalize-space(@key)) = $k]) gt 1 and not($k = 'link') and . is $props[lower-case(normalize-space(@key)) = $k][1]">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> has the property "<xsl:value-of select="normalize-space(@key)"/>" more than once: keep one (only "link" can be repeated).</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>

      <!-- what is drawn -->
      <xsl:variable name="drawn" select="for $id in distinct-values($root//child/@archimateElement) return $model//element[@id = $id]"/>
      <xsl:variable name="sources" select="$drawn[normalize-space(@name) = '{source}']"/>
      <xsl:variable name="targets" select="$drawn[normalize-space(@name) = '{target}']"/>
      <xsl:variable name="realizers" select="$drawn[normalize-space(@name) = '{realizer}']"/>
      <xsl:if test="count($sources) != 1 or count($targets) gt 1">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> must draw one element named {source} (the element the rule is about) and, for a connection rule, one named {target} (it has <xsl:value-of select="count($sources)"/> {source} and <xsl:value-of select="count($targets)"/> {target}).</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="count($root//child[@archimateElement = ($sources, $targets)/@id]) gt count(($sources, $targets))">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> draws {source} or {target} more than once: draw each of them once.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="sourceFigure" select="$root//child[@archimateElement = $sources/@id]"/>
      <xsl:variable name="targetFigure" select="$root//child[@archimateElement = $targets/@id]"/>
      <xsl:variable name="drawnRelationships" select="for $c in $root//sourceConnection[@source = $sourceFigure/@id][@target = $targetFigure/@id]
            return $model//element[@id = $c/@archimateRelationship]"/>

      <xsl:variable name="min" select="f:count(f:prop($owner, 'min'), $what || ': min')"/>
      <xsl:variable name="max" select="f:count(f:prop($owner, 'max'), $what || ': max')"/>
      <xsl:variable name="kind" select="if (exists($targets)) then 'connection' else if (exists($min) or exists($max)) then 'view' else 'element'"/>

      <xsl:variable name="severity" select="lower-case((f:prop($owner, 'severity'), 'error')[1])"/>
      <xsl:if test="not($severity = ('error', 'warning', 'info'))">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: severity must be error, warning or info; it is "<xsl:value-of select="$severity"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="active" select="f:boolean(f:prop($owner, 'active'), true(), $what || ': active')"/>
      <xsl:variable name="scopes" select="for $t in f:list(f:prop($owner, 'diagramtype')) return f:typeName($t, $what || ': diagramType', $diagramTypes)"/>
      <xsl:if test="count($scopes) ne count(distinct-values($scopes))">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: diagramType lists a diagram type twice.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <!-- the element types: elementType / targetElementType, else the drawn ones -->
      <xsl:variable name="sourceTypes" select="if (exists(f:prop($owner, 'elementtype'))) then f:elementTypes(array { f:list(f:prop($owner, 'elementtype')) }, $what || ': elementType')
            else substring-after($sources/@xsi:type, ':')"/>
      <xsl:variable name="targetTypes" select="if (exists(f:prop($owner, 'targetelementtype'))) then f:elementTypes(array { f:list(f:prop($owner, 'targetelementtype')) }, $what || ': targetElementType')
            else substring-after($targets/@xsi:type, ':')"/>
      <xsl:variable name="connectionTypes" as="xs:string*">
         <xsl:choose>
            <xsl:when test="$kind != 'connection'"/>
            <xsl:when test="exists(f:prop($owner, 'connectiontype'))">
               <xsl:sequence select="f:connectionTypes(f:prop($owner, 'connectiontype'), $what || ': connectionType')"/>
            </xsl:when>
            <xsl:otherwise>
               <xsl:sequence select="distinct-values(for $r in $drawnRelationships return substring-after($r/@xsi:type, ':'))"/>
            </xsl:otherwise>
         </xsl:choose>
      </xsl:variable>
      <xsl:if test="$kind = 'connection' and empty($connectionTypes)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> draws no relationship from {source} to {target}: draw the connection that breaks the rule, or give the rule a connectionType property (e.g. "triggering", "any", or "any except serving, flow") when ArchiMate doesn't let you draw it.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <!-- conditions: properties drawn on {source}, {target}, the relationship and {realizer}s, and source.* / target.* / relationship.* on the rule -->
      <xsl:variable name="conditions" as="element()*">
         <xsl:for-each select="$sources/property[normalize-space(@key) != '']">
            <condition end="source" key="{normalize-space(@key)}" value="{normalize-space(@value)}"/>
         </xsl:for-each>
         <xsl:for-each select="$targets/property[normalize-space(@key) != '']">
            <condition end="target" key="{normalize-space(@key)}" value="{normalize-space(@value)}"/>
         </xsl:for-each>
         <xsl:for-each select="$drawnRelationships/property[normalize-space(@key) != '']">
            <condition end="relationship" key="{normalize-space(@key)}" value="{normalize-space(@value)}"/>
         </xsl:for-each>
         <xsl:for-each select="$realizers">
            <xsl:variable name="realizer" select="."/>
            <xsl:variable name="realized" select="$model//element[@xsi:type = 'archimate:RealizationRelationship'][@source = $realizer/@id][@target = ($sources, $targets)/@id]"/>
            <xsl:if test="count($realized) != 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: the {realizer} (<xsl:value-of select="substring-after(@xsi:type, ':')"/>) must realize {source} or {target}: draw one realization from it to one of them. Its properties are then read from the elements of its type that realize that end.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="empty(property[normalize-space(@key) != ''])">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: the {realizer} has no properties: give it what the realizing element must have (e.g. access-channel = customer), or remove it.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:for-each select="property[normalize-space(@key) != '']">
               <condition end="{if ($realized/@target = $sources/@id) then 'source' else 'target'}" key="{normalize-space(@key)}"
                     value="{normalize-space(@value)}" realizedBy="{substring-after($realizer/@xsi:type, ':')}"/>
            </xsl:for-each>
         </xsl:for-each>
         <xsl:for-each select="$props[matches(lower-case(normalize-space(@key)), '^(source|target|relationship)\..+')]">
            <condition end="{lower-case(substring-before(normalize-space(@key), '.'))}" key="{normalize-space(substring-after(normalize-space(@key), '.'))}" value="{normalize-space(@value)}"/>
         </xsl:for-each>
      </xsl:variable>
      <xsl:for-each select="$conditions[@value = '']">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: the condition "<xsl:value-of select="@key"/>" on the <xsl:value-of select="@end"/> has no value. Give the value it must have (several separated by commas, "default" for no value), or remove the property.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:if test="$kind != 'connection' and exists($conditions[@end = ('target', 'relationship')])">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> has no {target}, so it can't have conditions on a target or a relationship.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <!-- checks of element and connection rules -->
      <xsl:variable name="required" select="f:list(f:prop($owner, 'requiredproperties'))"/>
      <xsl:variable name="realName" select="f:boolean(f:prop($owner, 'realname'), false(), $what || ': realName')"/>
      <xsl:variable name="linkType" select="f:prop($owner, 'requiredlink.connectiontype')"/>
      <xsl:variable name="linkElement" select="f:prop($owner, 'requiredlink.elementtype')"/>
      <xsl:if test="exists($linkType) and empty($linkElement)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: requiredLink.connectionType needs requiredLink.elementType: the type of the element the link must reach.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="fix" as="element()?">
         <xsl:call-template name="rule-fix">
            <xsl:with-param name="owner" select="$owner"/>
            <xsl:with-param name="what" select="$what"/>
         </xsl:call-template>
      </xsl:variable>

      <xsl:choose>
         <xsl:when test="$kind = 'connection'">
            <xsl:for-each select="('requiredlink.connectiontype', 'requiredlink.elementtype', 'realname', 'min', 'max')[exists(f:prop($owner, .))]">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> is a connection rule (it draws a {target}), so it can't have "<xsl:value-of select="."/>": that is for a rule drawing {source} alone.</xsl:with-param></xsl:call-template>
            </xsl:for-each>
            <xsl:if test="$fix/@type = 'change-type'">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: the change-type fix changes an element: it is for a rule drawing {source} alone.</xsl:with-param></xsl:call-template>
            </xsl:if>
         </xsl:when>
         <xsl:when test="$kind = 'view'">
            <xsl:for-each select="('targetelementtype', 'connectiontype', 'requiredproperties', 'requiredlink.connectiontype', 'requiredlink.elementtype', 'realname', 'fix')[exists(f:prop($owner, .))]">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> is a view rule (it has min or max: it counts the {source} elements on a view), so it can't have "<xsl:value-of select="."/>".</xsl:with-param></xsl:call-template>
            </xsl:for-each>
            <xsl:if test="exists($min) and exists($max) and $min gt $max">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: min (<xsl:value-of select="$min"/>) is more than max (<xsl:value-of select="$max"/>).</xsl:with-param></xsl:call-template>
            </xsl:if>
         </xsl:when>
         <xsl:otherwise>
            <xsl:for-each select="('targetelementtype', 'connectiontype')[exists(f:prop($owner, .))]">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> draws no {target}, so it can't have "<xsl:value-of select="."/>". Draw a {target} and the connection between them for a connection rule.</xsl:with-param></xsl:call-template>
            </xsl:for-each>
            <xsl:if test="exists($fix) and not($fix/@type = 'change-type')">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> is an element rule ({source} alone), so its fix can only be change-type.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="empty($required) and not($realName) and empty($linkElement) and empty($fix)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> draws {source} alone but checks nothing. Give it requiredProperties, requiredLink.elementType, realName = true or a change-type fix (an element rule), or min / max (a view rule), or draw a {target} and the connection that breaks the rule (a connection rule).</xsl:with-param></xsl:call-template>
            </xsl:if>
         </xsl:otherwise>
      </xsl:choose>

      <rule name="{$name}" view="{$view/@id}" scope="{$scope}" kind="{$kind}" severity="{$severity}" active="{$active}"
            sourceTypes="{string-join(distinct-values($sourceTypes), ' ')}">
         <xsl:if test="$kind = 'connection'">
            <xsl:attribute name="connectionTypes" select="string-join(distinct-values($connectionTypes), ' ')"/>
            <xsl:attribute name="targetTypes" select="string-join(distinct-values($targetTypes), ' ')"/>
         </xsl:if>
         <xsl:if test="exists($min)"><xsl:attribute name="min" select="$min"/></xsl:if>
         <xsl:if test="exists($max)"><xsl:attribute name="max" select="$max"/></xsl:if>
         <xsl:if test="$realName"><xsl:attribute name="realName" select="'true'"/></xsl:if>
         <xsl:for-each select="$scopes"><diagramType name="{.}"/></xsl:for-each>
         <documentation><xsl:value-of select="replace(string($owner/documentation[1]), '^\s+|\s+$', '')"/></documentation>
         <xsl:for-each select="$props[lower-case(normalize-space(@key)) = 'link']">
            <xsl:variable name="v" select="normalize-space(@value)"/>
            <xsl:variable name="url" select="normalize-space(if (contains($v, '|')) then replace($v, '^.*\|', '') else $v)"/>
            <xsl:variable name="label" select="normalize-space(if (contains($v, '|')) then replace($v, '\|[^|]*$', '') else $v)"/>
            <xsl:if test="not(matches($url, '^(https?|mailto|file):', 'i'))">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: the link "<xsl:value-of select="$v"/>" must be a web address (https://...), optionally after a label and "|", e.g. "ArchiMate specification | https://pubs.opengroup.org/architecture/archimate3-doc/".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <link label="{if ($label = '') then $url else $label}" url="{$url}"/>
         </xsl:for-each>
         <xsl:sequence select="$conditions"/>
         <xsl:for-each select="$required"><required key="{.}"/></xsl:for-each>
         <xsl:if test="exists($linkElement)">
            <requiredLink connectionTypes="{string-join(f:connectionTypes(($linkType, 'any')[1], $what || ': requiredLink.connectionType'), ' ')}"
                  types="{string-join(f:elementTypes(array { f:list($linkElement) }, $what || ': requiredLink.elementType'), ' ')}"/>
         </xsl:if>
         <xsl:sequence select="$fix"/>
      </rule>
   </xsl:template>

   <!-- The rule's fix, from its fix and fix.* properties, or nothing -->
   <xsl:template name="rule-fix" as="element()?">
      <xsl:param name="owner" as="element()"/>
      <xsl:param name="what" as="xs:string"/>
      <xsl:variable name="raw" select="f:prop($owner, 'fix')"/>
      <xsl:variable name="others" select="$owner/property[starts-with(lower-case(normalize-space(@key)), 'fix.')]"/>
      <xsl:if test="empty($raw) and exists($others)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/> has "<xsl:value-of select="normalize-space($others[1]/@key)"/>" but no "fix" property saying which fix: remove, update-property, update-relationship, create-object or change-type.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="exists($raw)">
         <xsl:variable name="type" select="replace(lower-case($raw), '[\s_]+', '-')"/>
         <xsl:variable name="where" select="$what || ': fix ' || $type"/>
         <fix type="{if ($type = 'remove-relationship') then 'remove' else $type}">
            <xsl:choose>
               <xsl:when test="$type = ('remove', 'remove-relationship')"/>
               <xsl:when test="$type = 'update-property'">
                  <xsl:variable name="element" select="lower-case((f:prop($owner, 'fix.element'), 'source')[1])"/>
                  <xsl:if test="not($element = ('source', 'target', 'both'))">
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: fix.element must be source, target or both.</xsl:with-param></xsl:call-template>
                  </xsl:if>
                  <xsl:attribute name="element" select="$element"/>
                  <xsl:attribute name="key" select="f:text(f:prop($owner, 'fix.key'), $where || ': fix.key', true())"/>
                  <xsl:if test="exists(f:prop($owner, 'fix.value'))">
                     <xsl:attribute name="value" select="f:prop($owner, 'fix.value')"/>
                  </xsl:if>
               </xsl:when>
               <xsl:when test="$type = 'update-relationship'">
                  <xsl:attribute name="relationship" select="f:relationship(f:prop($owner, 'fix.relationship'), $where || ': fix.relationship')"/>
               </xsl:when>
               <xsl:when test="$type = 'create-object'">
                  <xsl:attribute name="name" select="f:text(f:prop($owner, 'fix.name'), $where || ': fix.name', true())"/>
                  <xsl:attribute name="elementType" select="f:elementType(f:prop($owner, 'fix.elementtype'), $where || ': fix.elementType')"/>
                  <xsl:if test="exists(f:prop($owner, 'fix.source'))">
                     <xsl:attribute name="sourceRelationship" select="f:relationship(f:prop($owner, 'fix.source'), $where || ': fix.source')"/>
                  </xsl:if>
                  <xsl:if test="exists(f:prop($owner, 'fix.target'))">
                     <xsl:attribute name="targetRelationship" select="f:relationship(f:prop($owner, 'fix.target'), $where || ': fix.target')"/>
                  </xsl:if>
               </xsl:when>
               <xsl:when test="$type = 'change-type'">
                  <xsl:attribute name="elementType" select="f:elementType(f:prop($owner, 'fix.elementtype'), $where || ': fix.elementType')"/>
               </xsl:when>
               <xsl:otherwise>
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$what"/>: fix "<xsl:value-of select="$raw"/>" is not a fix. Use remove, update-property, update-relationship, create-object or (for {source} alone) change-type.</xsl:with-param></xsl:call-template>
               </xsl:otherwise>
            </xsl:choose>
         </fix>
      </xsl:if>
   </xsl:template>

   <!-- rules.json: { "rules": [ ... ] }, in the model's order, keys in a fixed order -->
   <xsl:function name="f:rulesJson" as="xs:string">
      <xsl:param name="rules" as="element()*"/>
      <xsl:variable name="json" as="element()">
         <fn:map>
            <fn:string key="comment">Validation rules, built from the rule views of the patterns model. Generated by the build: edit the rules in Archi, not here.</fn:string>
            <fn:array key="rules">
               <xsl:for-each select="$rules">
                  <fn:map>
                     <fn:string key="name"><xsl:value-of select="@name"/></fn:string>
                     <fn:string key="kind"><xsl:value-of select="@kind"/></fn:string>
                     <fn:boolean key="active"><xsl:value-of select="@active"/></fn:boolean>
                     <fn:string key="severity"><xsl:value-of select="@severity"/></fn:string>
                     <fn:array key="diagramTypes">
                        <xsl:for-each select="diagramType"><fn:string><xsl:value-of select="@name"/></fn:string></xsl:for-each>
                     </fn:array>
                     <fn:string key="documentation"><xsl:value-of select="documentation"/></fn:string>
                     <fn:array key="links">
                        <xsl:for-each select="link">
                           <fn:map>
                              <fn:string key="label"><xsl:value-of select="@label"/></fn:string>
                              <fn:string key="url"><xsl:value-of select="@url"/></fn:string>
                           </fn:map>
                        </xsl:for-each>
                     </fn:array>
                     <fn:string key="view"><xsl:value-of select="@view"/></fn:string>
                     <fn:string key="grouping"><xsl:value-of select="@scope"/></fn:string>
                     <xsl:sequence select="f:jsonTypes('sourceTypes', @sourceTypes)"/>
                     <xsl:if test="@kind = 'connection'">
                        <xsl:sequence select="f:jsonTypes('connectionTypes', @connectionTypes)"/>
                        <xsl:sequence select="f:jsonTypes('targetTypes', @targetTypes)"/>
                     </xsl:if>
                     <fn:array key="conditions">
                        <xsl:for-each select="condition">
                           <fn:map>
                              <fn:string key="end"><xsl:value-of select="@end"/></fn:string>
                              <fn:string key="key"><xsl:value-of select="@key"/></fn:string>
                              <fn:string key="value"><xsl:value-of select="@value"/></fn:string>
                              <xsl:if test="@realizedBy">
                                 <xsl:sequence select="f:jsonTypes('realizedBy', @realizedBy)"/>
                              </xsl:if>
                           </fn:map>
                        </xsl:for-each>
                     </fn:array>
                     <xsl:if test="required">
                        <fn:array key="requiredProperties">
                           <xsl:for-each select="required"><fn:string><xsl:value-of select="@key"/></fn:string></xsl:for-each>
                        </fn:array>
                     </xsl:if>
                     <xsl:for-each select="requiredLink">
                        <fn:map key="requiredLink">
                           <xsl:sequence select="f:jsonTypes('connectionTypes', @connectionTypes)"/>
                           <xsl:sequence select="f:jsonTypes('elementTypes', @types)"/>
                        </fn:map>
                     </xsl:for-each>
                     <xsl:if test="@realName"><fn:boolean key="realName">true</fn:boolean></xsl:if>
                     <xsl:if test="@min"><fn:number key="min"><xsl:value-of select="@min"/></fn:number></xsl:if>
                     <xsl:if test="@max"><fn:number key="max"><xsl:value-of select="@max"/></fn:number></xsl:if>
                     <xsl:for-each select="fix">
                        <fn:map key="fix">
                           <xsl:for-each select="@*">
                              <fn:string key="{local-name()}"><xsl:value-of select="."/></fn:string>
                           </xsl:for-each>
                        </fn:map>
                     </xsl:for-each>
                  </fn:map>
               </xsl:for-each>
            </fn:array>
         </fn:map>
      </xsl:variable>
      <xsl:sequence select="xml-to-json($json, map { 'indent': true() })"/>
   </xsl:function>

   <xsl:function name="f:jsonTypes" as="element()">
      <xsl:param name="key" as="xs:string"/>
      <xsl:param name="types"/>
      <fn:array key="{$key}">
         <xsl:for-each select="tokenize(string($types))"><fn:string><xsl:value-of select="."/></fn:string></xsl:for-each>
      </fn:array>
   </xsl:function>
</xsl:stylesheet>
