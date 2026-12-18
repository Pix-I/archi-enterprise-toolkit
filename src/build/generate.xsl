<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns the files of config/model/views/generate/ ($generateDir, a URL, and $generateFiles,
  their names separated by "/") into generate.xml, which the plugin reads at runtime
  (Archi Toolbox > Generate):

    <generate>
       <generation name="Business to application 1" from="Business support" to="Application architecture"
                   remove="BusinessActor BusinessRole ..." keep="BusinessActor BusinessObject"/>
    </generate>

  Each file is an array of generation rules; see generate.md:
    [
      {
        "diagramType": ["Application architecture"],
        "from": ["Business support"],
        "removeElements": ["$BusinessElements$"],
        "keepElements": ["business-actor", "business-object"],
        "description": "..."
      }
    ]
  "diagramType" is the diagram types generated, "from" the diagram types of the view they
  are generated from: each "from" must list each "diagramType" in its connectedDiagrams
  (diagram-types.json), and a pair of diagram types has one generation rule at most.
  "removeElements" (required) and "keepElements" (optional, kept even when removeElements
  names them) take element types as in the rules: a type, a group such as
  $BusinessElements$, "any", or an array of them. "description" is a note, left out of
  generate.xml.
  "connect" (optional) links each element of "elementType" on the new view to an element
  of another type, through a relationship of "connectionType"; "source" (or "target") is
  the other element's type and its end of the relationship. Every such relationship the
  model already has is drawn, with its element; when there is none, an element named
  "name" ({name} is the element's name) is created (or reused) with a new relationship:
      "connect": [ { "elementType": "application-service", "connectionType": "realization",
                     "source": "application-component", "name": "{name} component" } ]
  written <connect types relationship end="source" otherType name/>. "copyProperties"
  (optional) names properties a created element takes from the element it is made for
  (e.g. ["access-channel"]), written <copy key/>. "applicationPatterns" (optional): true, or
  { "minScore": 0.35 }: when the model has no such relationship, an application pattern of
  the patterns model is applied instead of creating the element, when the element follows one
  or its name matches one with at least minScore (default 0.35), written
  applicationPatterns="<minScore>".
  "requiredProperties" (optional): the elements of these types the new view would copy must
  have these properties, not empty, or Generate stops and lists them:
      "requiredProperties": [ { "elementType": "application-service", "properties": ["access-channel"] } ]
  written <required types key/> per property.
  "requiredConnectionProperties" (optional): the same for the relationships the new view
  would copy between an element of "elementType" and one of "otherElementType" (either
  direction), of the "connectionType" relationships:
      "requiredConnectionProperties": [ { "elementType": "application-component",
          "connectionType": ["flow", "triggering", "serving"], "otherElementType": "application-component",
          "properties": ["access-channel", "Protocol"] } ]
  written <requiredConnection types relationships otherTypes key/> per property.
  "skipWithoutProperties" (optional): the elements of these types that miss one of these
  properties (or have it empty) are left out of the new view, with their connections, as
  removeElements does (checked before requiredProperties):
      "skipWithoutProperties": [ { "elementType": "application-component", "properties": ["technology-stack"] } ]
  written <skip types key/> per property.
  "specialize" (optional): the elements of these types copied from the source view get this
  Archi specialization (created when the model doesn't have it):
      "specialize": [ { "elementType": "application-service", "name": "Business support service" } ]
  written <specialize types name/>.
  "addElements" (optional): when an element of the new view of "when"'s elementType has the
  property (one item of a comma-separated list, case ignored), an element of "elementType"
  named "name" is added (reused when the model has one) with "properties", linked by
  "link" to the elements of that type and name on the view, and by "trigger" to the
  elements of its type linked to the matching elements ("linkedTo": only the matching
  elements drawn connected to one of these types on the source view):
      "addElements": [ { "when": { "elementType": "application-service", "key": "access-channel", "value": "customer" },
          "elementType": "application-component", "name": "Phone banking app",
          "properties": [ { "key": "technology-stack", "value": "phone app" } ],
          "link": { "connectionType": "serving", "elementType": "business-actor", "name": "Customer" },
          "trigger": { "connectionType": "triggering", "elementType": "application-component", "linkedTo": "business-process",
                       "properties": [ { "key": "Protocol", "value": "REST" } ] } } ]
  written <add whenTypes whenKey whenValue type name><property key value/>
  <link types relationship name/><trigger types relationship linkedTo><property key value/></trigger></add>.
  "applyTechnologyStacks" (optional, true or false): the technology stack templates of the
  patterns model (config/model/patterns/patterns.json) are applied to the elements of the new view
  they fit, written stacks="true".
  "applyPatterns" (optional, true or false): after the technology stacks, the patterns of the
  patterns model that have matching rules (connectionType, source.<property>,
  target.<property>) are applied to the relationships of the new view they fit, written
  patterns="true".
  "directConnections" (optional): elements of "elementType" linked on the source view
  through elements of a "through" type nested in them (e.g. a component's application
  service serving another component) that the rule leaves out get a direct relationship
  of "connectionType" on the new view, e.g.
      "directConnections": [ { "elementType": "application-component",
          "through": ["application-service", "application-interface"], "connectionType": "serving" } ]
  written <direct types through relationship/>.
  "setOnLinked" (optional): both ends of every relationship the rule creates (connect and
  addElements) get these properties when they have no value for them, e.g.
      "setOnLinked": [ { "key": "Status", "value": "Modified" } ]
  written <setOnLinked key value/>.

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      exclude-result-prefixes="#all">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:include href="types-common.xsl"/>
   <xsl:include href="diagram-types-common.xsl"/>

   <xsl:param name="generateDir" as="xs:string" required="yes"/>
   <xsl:param name="generateFiles" as="xs:string" required="yes"/>
   <xsl:param name="diagramTypesFile" as="xs:string" required="yes"/>
   <xsl:variable name="diagramTypes" select="f:diagramTypes($diagramTypesFile)"/>

   <!-- An optional array of objects: its members -->
   <xsl:function name="f:list" as="map(*)*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:param name="shape" as="xs:string"/>
      <xsl:if test="exists($value) and (not($value instance of array(*)) or (some $v in $value?* satisfies not($v instance of map(*))))">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> must be an array of <xsl:value-of select="$shape"/>.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:sequence select="$value?*"/>
   </xsl:function>

   <!-- Stops the build on a field that isn't one of the keys -->
   <xsl:function name="f:keys" as="empty-sequence()">
      <xsl:param name="object" as="map(*)"/>
      <xsl:param name="keys" as="xs:string*"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:for-each select="map:keys($object)[not(. = $keys)]">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> has an unknown field "<xsl:value-of select="."/>": use <xsl:value-of select="for $k in $keys return '&quot;' || $k || '&quot;'" separator=", "/>.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
   </xsl:function>

   <!-- An optional array of { "key": ..., "value": ... }: <property key value/> each -->
   <xsl:function name="f:properties" as="element()*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:for-each select="f:list($value, $where, '{ &quot;key&quot;: ..., &quot;value&quot;: ... }')">
         <xsl:variable name="pwhere" select="$where || ' ' || position()"/>
         <xsl:sequence select="f:keys(., ('key', 'value'), $pwhere)"/>
         <property key="{normalize-space(f:text(.?key, $pwhere || ' key', true()))}" value="{f:text(.?value, $pwhere || ' value', true())}"/>
      </xsl:for-each>
   </xsl:function>

   <xsl:template match="/">
      <xsl:variable name="files" select="sort(tokenize($generateFiles, '/')[ends-with(lower-case(.), '.json')], (), function($f) { lower-case($f) })"/>
      <xsl:variable name="all" as="element()*">
         <xsl:for-each select="$files">
            <xsl:variable name="file" select="."/>
            <xsl:variable name="name" select="normalize-space(replace($file, '\.[jJ][sS][oO][nN]$', ''))"/>
            <xsl:variable name="label" select="'generate/' || $file"/>
            <xsl:variable name="text" as="xs:string">
               <xsl:try select="unparsed-text(resolve-uri(encode-for-uri($file), $generateDir), 'UTF-8')">
                  <xsl:catch>
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the file can't be read as UTF-8 text.</xsl:with-param></xsl:call-template>
                  </xsl:catch>
               </xsl:try>
            </xsl:variable>
            <xsl:variable name="json" as="item()?">
               <xsl:try select="parse-json($text)">
                  <xsl:catch>
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:with-param></xsl:call-template>
                  </xsl:catch>
               </xsl:try>
            </xsl:variable>
            <xsl:if test="not($json instance of array(*))">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the file must be an array of generation rules: [ { "diagramType": [...], "from": [...], "removeElements": [...] } ].</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:for-each select="$json?*">
               <xsl:variable name="n" select="position()"/>
               <xsl:variable name="where" select="$label || ': rule ' || $n"/>
               <xsl:if test="not(. instance of map(*))">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> must be an object.</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:for-each select="map:keys(.)[not(. = ('diagramType', 'from', 'removeElements', 'keepElements', 'connect', 'requiredProperties', 'requiredConnectionProperties', 'skipWithoutProperties', 'specialize', 'addElements', 'setOnLinked', 'applyTechnologyStacks', 'applyPatterns', 'directConnections', 'description'))]">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> has an unknown field "<xsl:value-of select="."/>": use "diagramType", "from", "removeElements", "keepElements", "connect", "requiredProperties", "requiredConnectionProperties", "skipWithoutProperties", "specialize", "addElements", "setOnLinked", "applyTechnologyStacks", "applyPatterns", "directConnections" and "description".</xsl:with-param></xsl:call-template>
               </xsl:for-each>
               <xsl:if test="exists(.?description) and not(.?description instance of xs:string)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "description" must be text.</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:variable name="to" select="f:diagramTypeNames(.?diagramType, $where, $diagramTypes)"/>
               <xsl:if test="not(.?from instance of array(*)) or array:size(.?from) = 0">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> needs "from": the list of diagram types of the view it generates from, e.g. ["<xsl:value-of select="$diagramTypes[1]?name"/>"].</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:variable name="from" select="for $v in .?from?* return f:typeName($v, $where || ' from', $diagramTypes)"/>
               <xsl:if test="count($from) ne count(distinct-values($from))">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "from" lists a diagram type twice.</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:if test="empty(.?removeElements)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> needs "removeElements": the element types the generated view leaves out, e.g. ["$BusinessElements$"].</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:variable name="remove" select="f:elementTypes(.?removeElements, $where || ' removeElements')"/>
               <xsl:variable name="keep" select="if (exists(.?keepElements)) then f:elementTypes(.?keepElements, $where || ' keepElements') else ()"/>
               <xsl:variable name="connect" as="element()*">
                  <xsl:if test="exists(.?connect) and not(.?connect instance of array(*))">
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "connect" must be an array of { "elementType": ..., "connectionType": ..., "source" or "target": ..., "name": ... }.</xsl:with-param></xsl:call-template>
                  </xsl:if>
                  <xsl:for-each select=".?connect?*">
                     <xsl:variable name="cwhere" select="$where || ' connect ' || position()"/>
                     <xsl:if test="not(. instance of map(*))">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$cwhere"/> must be an object.</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:for-each select="map:keys(.)[not(. = ('elementType', 'connectionType', 'source', 'target', 'name', 'copyProperties', 'applicationPatterns'))]">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$cwhere"/> has an unknown field "<xsl:value-of select="."/>": use "elementType", "connectionType", "source" or "target", "name", "copyProperties" and "applicationPatterns".</xsl:with-param></xsl:call-template>
                     </xsl:for-each>
                     <xsl:variable name="ap" select=".?applicationPatterns"/>
                     <xsl:variable name="minScore" as="xs:string?">
                        <xsl:choose>
                           <xsl:when test="empty($ap) or ($ap instance of xs:boolean and not($ap))"/>
                           <xsl:when test="$ap instance of xs:boolean">0.35</xsl:when>
                           <xsl:when test="$ap instance of map(*) and (every $k in map:keys($ap) satisfies $k = 'minScore')
                                           and (empty($ap?minScore) or ($ap?minScore instance of xs:double and $ap?minScore gt 0 and $ap?minScore le 1))">
                              <xsl:sequence select="if (exists($ap?minScore)) then string($ap?minScore) else '0.35'"/>
                           </xsl:when>
                           <xsl:otherwise>
                              <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$cwhere"/> "applicationPatterns" must be true, false or { "minScore": &lt;a number above 0, at most 1&gt; }, e.g. { "minScore": 0.35 }.</xsl:with-param></xsl:call-template>
                           </xsl:otherwise>
                        </xsl:choose>
                     </xsl:variable>
                     <xsl:if test="count((.?source, .?target)) ne 1">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$cwhere"/> needs "source" or "target" (not both): the type of the element at the other end, and which end of the relationship it is.</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:variable name="end" select="if (exists(.?source)) then 'source' else 'target'"/>
                     <xsl:variable name="label" select="f:text(.?name, $cwhere || ' name', true())"/>
                     <!-- a placeholder of the element: {name}, {cleanName} or {<property>}, optionally with :/regex/ -->
                     <xsl:if test="not(matches($label, '\{[^{}:/]+(\}|:/)'))">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$cwhere"/> "name" must contain a placeholder of the element: {name} (its name), {cleanName} (the text in its name's brackets) or {&lt;property&gt;}, optionally with a regex (e.g. {name:/^\(([A-Za-z]{4})/}), e.g. "{name} component".</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:if test="exists(.?copyProperties) and (not(.?copyProperties instance of array(*)) or array:size(.?copyProperties) = 0
                                   or (some $p in .?copyProperties?* satisfies not($p instance of xs:string) or normalize-space($p) = ''))">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$cwhere"/> "copyProperties" must be a non-empty array of property names, e.g. ["access-channel"].</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <connect types="{f:elementTypes(.?elementType, $cwhere || ' elementType')}"
                              relationship="{f:relationship(.?connectionType, $cwhere || ' connectionType')}"
                              end="{$end}"
                              otherType="{f:elementType(if ($end = 'source') then .?source else .?target, $cwhere || ' ' || $end)}"
                              name="{$label}">
                        <xsl:if test="exists($minScore)">
                           <xsl:attribute name="applicationPatterns" select="$minScore"/>
                        </xsl:if>
                        <xsl:for-each select=".?copyProperties?*">
                           <copy key="{normalize-space(.)}"/>
                        </xsl:for-each>
                     </connect>
                  </xsl:for-each>
               </xsl:variable>
               <xsl:variable name="required" as="element()*">
                  <xsl:for-each select="f:list(.?requiredProperties, $where || ' requiredProperties', '{ &quot;elementType&quot;: ..., &quot;properties&quot;: [...] }')">
                     <xsl:variable name="rwhere" select="$where || ' requiredProperties ' || position()"/>
                     <xsl:sequence select="f:keys(., ('elementType', 'properties'), $rwhere)"/>
                     <xsl:if test="not(.?properties instance of array(*)) or array:size(.?properties) = 0
                                   or (some $p in .?properties?* satisfies not($p instance of xs:string) or normalize-space($p) = '')">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$rwhere"/> "properties" must be a non-empty array of property names, e.g. ["access-channel"].</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:variable name="types" select="f:elementTypes(.?elementType, $rwhere || ' elementType')"/>
                     <xsl:for-each select=".?properties?*">
                        <required types="{$types}" key="{normalize-space(.)}"/>
                     </xsl:for-each>
                  </xsl:for-each>
               </xsl:variable>
               <xsl:variable name="skip" as="element()*">
                  <xsl:for-each select="f:list(.?skipWithoutProperties, $where || ' skipWithoutProperties', '{ &quot;elementType&quot;: ..., &quot;properties&quot;: [...] }')">
                     <xsl:variable name="rwhere" select="$where || ' skipWithoutProperties ' || position()"/>
                     <xsl:sequence select="f:keys(., ('elementType', 'properties'), $rwhere)"/>
                     <xsl:if test="not(.?properties instance of array(*)) or array:size(.?properties) = 0
                                   or (some $p in .?properties?* satisfies not($p instance of xs:string) or normalize-space($p) = '')">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$rwhere"/> "properties" must be a non-empty array of property names, e.g. ["technology-stack"].</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:variable name="types" select="f:elementTypes(.?elementType, $rwhere || ' elementType')"/>
                     <xsl:for-each select=".?properties?*">
                        <skip types="{$types}" key="{normalize-space(.)}"/>
                     </xsl:for-each>
                  </xsl:for-each>
               </xsl:variable>
               <xsl:variable name="requiredConnections" as="element()*">
                  <xsl:for-each select="f:list(.?requiredConnectionProperties, $where || ' requiredConnectionProperties', '{ &quot;elementType&quot;: ..., &quot;connectionType&quot;: ..., &quot;otherElementType&quot;: ..., &quot;properties&quot;: [...] }')">
                     <xsl:variable name="rwhere" select="$where || ' requiredConnectionProperties ' || position()"/>
                     <xsl:sequence select="f:keys(., ('elementType', 'connectionType', 'otherElementType', 'properties'), $rwhere)"/>
                     <xsl:if test="not(.?properties instance of array(*)) or array:size(.?properties) = 0
                                   or (some $p in .?properties?* satisfies not($p instance of xs:string) or normalize-space($p) = '')">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$rwhere"/> "properties" must be a non-empty array of property names, e.g. ["Protocol"].</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:variable name="types" select="f:elementTypes(.?elementType, $rwhere || ' elementType')"/>
                     <xsl:variable name="relationships" select="f:relationships(.?connectionType, $rwhere || ' connectionType')"/>
                     <xsl:variable name="otherTypes" select="f:elementTypes(.?otherElementType, $rwhere || ' otherElementType')"/>
                     <xsl:for-each select=".?properties?*">
                        <requiredConnection types="{$types}" relationships="{$relationships}" otherTypes="{$otherTypes}" key="{normalize-space(.)}"/>
                     </xsl:for-each>
                  </xsl:for-each>
               </xsl:variable>
               <xsl:variable name="specialize" as="element()*">
                  <xsl:for-each select="f:list(.?specialize, $where || ' specialize', '{ &quot;elementType&quot;: ..., &quot;name&quot;: ... }')">
                     <xsl:variable name="swhere" select="$where || ' specialize ' || position()"/>
                     <xsl:sequence select="f:keys(., ('elementType', 'name'), $swhere)"/>
                     <specialize types="{f:elementTypes(.?elementType, $swhere || ' elementType')}"
                                 name="{normalize-space(f:text(.?name, $swhere || ' name', true()))}"/>
                  </xsl:for-each>
               </xsl:variable>
               <xsl:variable name="add" as="element()*">
                  <xsl:for-each select="f:list(.?addElements, $where || ' addElements', '{ &quot;when&quot;: ..., &quot;elementType&quot;: ..., &quot;name&quot;: ... }')">
                     <xsl:variable name="awhere" select="$where || ' addElements ' || position()"/>
                     <xsl:sequence select="f:keys(., ('when', 'elementType', 'name', 'properties', 'link', 'trigger'), $awhere)"/>
                     <xsl:if test="not(.?when instance of map(*))">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$awhere"/> needs "when": { "elementType": ..., "key": ..., "value": ... }, the elements whose property makes it add the element.</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:sequence select="f:keys(.?when, ('elementType', 'key', 'value'), $awhere || ' when')"/>
                     <add whenTypes="{f:elementTypes(.?when?elementType, $awhere || ' when elementType')}"
                          whenKey="{normalize-space(f:text(.?when?key, $awhere || ' when key', true()))}"
                          whenValue="{normalize-space(f:text(.?when?value, $awhere || ' when value', true()))}"
                          type="{f:elementType(.?elementType, $awhere || ' elementType')}"
                          name="{normalize-space(f:text(.?name, $awhere || ' name', true()))}">
                        <xsl:sequence select="f:properties(.?properties, $awhere || ' properties')"/>
                        <xsl:if test="exists(.?link)">
                           <xsl:variable name="lwhere" select="$awhere || ' link'"/>
                           <xsl:if test="not(.?link instance of map(*))">
                              <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$lwhere"/> must be { "connectionType": ..., "elementType": ..., "name": ... }.</xsl:with-param></xsl:call-template>
                           </xsl:if>
                           <xsl:sequence select="f:keys(.?link, ('connectionType', 'elementType', 'name'), $lwhere)"/>
                           <link types="{f:elementTypes(.?link?elementType, $lwhere || ' elementType')}"
                                 relationship="{f:relationship(.?link?connectionType, $lwhere || ' connectionType')}"
                                 name="{normalize-space(f:text(.?link?name, $lwhere || ' name', true()))}"/>
                        </xsl:if>
                        <xsl:if test="exists(.?trigger)">
                           <xsl:variable name="twhere" select="$awhere || ' trigger'"/>
                           <xsl:if test="not(.?trigger instance of map(*))">
                              <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$twhere"/> must be { "connectionType": ..., "elementType": ..., "linkedTo": ..., "properties": [...] }.</xsl:with-param></xsl:call-template>
                           </xsl:if>
                           <xsl:sequence select="f:keys(.?trigger, ('connectionType', 'elementType', 'linkedTo', 'properties'), $twhere)"/>
                           <trigger types="{f:elementTypes(.?trigger?elementType, $twhere || ' elementType')}"
                                    relationship="{f:relationship(.?trigger?connectionType, $twhere || ' connectionType')}"
                                    linkedTo="{if (exists(.?trigger?linkedTo)) then f:elementTypes(.?trigger?linkedTo, $twhere || ' linkedTo') else ''}">
                              <xsl:sequence select="f:properties(.?trigger?properties, $twhere || ' properties')"/>
                           </trigger>
                        </xsl:if>
                     </add>
                  </xsl:for-each>
               </xsl:variable>
               <xsl:if test="exists(.?applyTechnologyStacks) and not(.?applyTechnologyStacks instance of xs:boolean)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "applyTechnologyStacks" must be true or false.</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:variable name="stacks" select=".?applyTechnologyStacks = true()"/>
               <xsl:if test="exists(.?applyPatterns) and not(.?applyPatterns instance of xs:boolean)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "applyPatterns" must be true or false.</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:variable name="patterns" select=".?applyPatterns = true()"/>
               <xsl:variable name="direct" as="element()*">
                  <xsl:for-each select="f:list(.?directConnections, $where || ' directConnections', '{ &quot;elementType&quot;: ..., &quot;through&quot;: ..., &quot;connectionType&quot;: ... }')">
                     <xsl:variable name="dwhere" select="$where || ' directConnections ' || position()"/>
                     <xsl:sequence select="f:keys(., ('elementType', 'through', 'connectionType'), $dwhere)"/>
                     <xsl:if test="empty(.?elementType) or empty(.?through) or empty(.?connectionType)">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$dwhere"/> needs "elementType" (the elements to link, e.g. application-component), "through" (the element types nested in them that the rule leaves out, e.g. application-service) and "connectionType" (e.g. serving).</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <direct types="{f:elementTypes(.?elementType, $dwhere || ' elementType')}"
                             through="{f:elementTypes(.?through, $dwhere || ' through')}"
                             relationship="{f:relationship(.?connectionType, $dwhere || ' connectionType')}"/>
                  </xsl:for-each>
               </xsl:variable>
               <xsl:variable name="setOnLinked" as="element()*">
                  <xsl:for-each select="f:properties(.?setOnLinked, $where || ' setOnLinked')">
                     <setOnLinked key="{@key}" value="{@value}"/>
                  </xsl:for-each>
               </xsl:variable>
               <xsl:for-each select="$from">
                  <xsl:variable name="source" select="."/>
                  <xsl:for-each select="$to">
                     <xsl:if test="not(. = $diagramTypes[?name = $source]?connected)">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "<xsl:value-of select="$source"/>" is not connected to "<xsl:value-of select="."/>". Add "<xsl:value-of select="."/>" to the connectedDiagrams of "<xsl:value-of select="$source"/>" in diagram-types.json.</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <generation name="{$name} {$n}" from="{$source}" to="{.}" remove="{$remove}" keep="{$keep}">
                        <xsl:if test="$stacks">
                           <xsl:attribute name="stacks" select="'true'"/>
                        </xsl:if>
                        <xsl:if test="$patterns">
                           <xsl:attribute name="patterns" select="'true'"/>
                        </xsl:if>
                        <xsl:sequence select="$connect, $required, $requiredConnections, $skip, $specialize, $add, $setOnLinked, $direct"/>
                     </generation>
                  </xsl:for-each>
               </xsl:for-each>
            </xsl:for-each>
         </xsl:for-each>
      </xsl:variable>
      <xsl:for-each select="$all">
         <xsl:variable name="same" select="$all[@from = current()/@from and @to = current()/@to]"/>
         <xsl:if test="count($same) gt 1 and . is $same[2]">
            <xsl:call-template name="config-error"><xsl:with-param name="text">generate: rules "<xsl:value-of select="$same[1]/@name"/>" and "<xsl:value-of select="$same[2]/@name"/>" both generate "<xsl:value-of select="@to"/>" from "<xsl:value-of select="@from"/>": keep one.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <generate>
         <xsl:sequence select="$all"/>
      </generate>
   </xsl:template>
</xsl:stylesheet>
